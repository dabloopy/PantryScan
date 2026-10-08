package com.pantryscan.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Allergen;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/*
 Reads and writes PantryItem rows in the pantry_item table.

 Ownership: every item belongs to one user_profile. The owner's id is a
 parameter here rather than a field on PantryItem -- the model doesn't need
 to know who owns it, and it keeps "which user?" an explicit choice at every
 call site.

 Column mapping:
   ingredients        TEXT[]  <- List<String>, label order kept
   declared_allergens TEXT[]  <- Set<Allergen> as enum names, sorted
   nutrition          JSONB   <- {"PROTEIN": 12.0, ...}, enum names as keys
 */
@Repository
public class PantryItemRepository {

    private static final TypeReference<Map<Nutrient, Double>> NUTRITION = new TypeReference<>() {};

    private static final String COLUMNS =
            "id, name, barcode, ingredients, declared_allergens, nutrition, quantity, unit";

    private final JdbcClient jdbc;
    private final ObjectMapper json = new ObjectMapper();

    public PantryItemRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /*
     Insert if the item has no id yet, otherwise update.
     On insert the generated id is assigned back onto the item.

     Updates also match on owner, so an item can't be overwritten through
     another user's id -- that throws instead of silently doing nothing.
     */
    public PantryItem save(long userProfileId, PantryItem item) {
        if (item.getId() == null) {
            long id = jdbc.sql("""
                            INSERT INTO pantry_item
                                (user_profile_id, name, barcode, ingredients,
                                 declared_allergens, nutrition, quantity, unit)
                            VALUES
                                (:owner, :name, :barcode, :ingredients,
                                 :allergens, CAST(:nutrition AS jsonb), :quantity, :unit)
                            RETURNING id
                            """)
                    .param("owner", userProfileId)
                    .params(fields(item))
                    .query(Long.class)
                    .single();
            item.assignId(id);
        } else {
            int updated = jdbc.sql("""
                            UPDATE pantry_item
                               SET name = :name, barcode = :barcode,
                                   ingredients = :ingredients,
                                   declared_allergens = :allergens,
                                   nutrition = CAST(:nutrition AS jsonb),
                                   quantity = :quantity, unit = :unit
                             WHERE id = :id AND user_profile_id = :owner
                            """)
                    .param("id", item.getId())
                    .param("owner", userProfileId)
                    .params(fields(item))
                    .update();
            if (updated == 0) {
                throw new IllegalStateException("no pantry_item " + item.getId()
                        + " owned by user_profile " + userProfileId);
            }
        }
        return item;
    }

    public Optional<PantryItem> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM pantry_item WHERE id = :id")
                .param("id", id)
                .query(rowMapper())
                .optional();
    }

    /**
     * Finds a pantry item by its ID and the ID of its owner.
     */
    public Optional<PantryItem> findByIdAndUser(long id, long userProfileId) {

        String sql = "SELECT " + COLUMNS + "  FROM pantry_item"
                        + " WHERE id = :id AND user_profile_id = :owner";

        return jdbc.sql(sql)
                    .param("id", id)
                    .param("owner", userProfileId)
                    .query(rowMapper())
                    .optional();
    }

    // One user's pantry, oldest first. Uses pantry_item_user_profile_id_idx.
    public List<PantryItem> findByUser(long userProfileId) {
        return jdbc.sql("SELECT " + COLUMNS
                        + " FROM pantry_item WHERE user_profile_id = :owner ORDER BY id")
                .param("owner", userProfileId)
                .query(rowMapper())
                .list();
    }

    // true if a row was deleted
    public boolean deleteById(long id) {
        return jdbc.sql("DELETE FROM pantry_item WHERE id = :id")
                .param("id", id)
                .update() > 0;
    }

    // --- mapping ---

    // Named parameters shared by INSERT and UPDATE.
    private Map<String, Object> fields(PantryItem item) {
        Map<String, Object> p = new HashMap<>();
        p.put("name", item.getName());
        p.put("barcode", item.getBarcode());   // may be null
        p.put("ingredients", item.getIngredients().toArray(String[]::new));
        p.put("allergens", inEnumOrder(item.getDeclaredAllergens()).stream()
                .map(Enum::name).toArray(String[]::new));
        p.put("nutrition", toJson(item.getNutrition()));
        p.put("quantity", item.getQuantity());
        p.put("unit", item.getUnit());
        return p;
    }

    // EnumSet iterates in declaration order, so the stored array is stable.
    // (EnumSet.copyOf would reject an empty Set, hence noneOf + addAll.)
    private static Set<Allergen> inEnumOrder(Set<Allergen> allergens) {
        EnumSet<Allergen> set = EnumSet.noneOf(Allergen.class);
        set.addAll(allergens);
        return set;
    }

    private RowMapper<PantryItem> rowMapper() {
        return (rs, rowNum) -> {
            Set<Allergen> allergens = EnumSet.noneOf(Allergen.class);
            for (String name : strings(rs.getArray("declared_allergens"))) {
                allergens.add(Allergen.valueOf(name));
            }
            PantryItem item = new PantryItem(
                    rs.getString("name"),
                    rs.getString("barcode"),
                    List.of(strings(rs.getArray("ingredients"))),
                    allergens,
                    fromJson(rs.getString("nutrition")),
                    rs.getDouble("quantity"),
                    rs.getString("unit"));
            item.assignId(rs.getLong("id"));
            return item;
        };
    }

    private static String[] strings(Array array) throws SQLException {
        return (String[]) array.getArray();
    }

    // EnumMap keeps keys in enum order, so the same facts always give the same JSON.
    private String toJson(NutritionFacts nutrition) {
        Map<Nutrient, Double> ordered = new EnumMap<>(Nutrient.class);
        ordered.putAll(nutrition.values());
        try {
            return json.writeValueAsString(ordered);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not serialise nutrition", e);
        }
    }

    private NutritionFacts fromJson(String text) {
        try {
            return new NutritionFacts(json.readValue(text, NUTRITION));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("bad nutrition JSON: " + text, e);
        }
    }
}
