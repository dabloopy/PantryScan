package com.pantryscan.repository;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.UserProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/*
 Round-trips PantryItem through a real Postgres (Docker required).
 Each test runs in a rolled-back transaction, same as UserProfileRepositoryTest.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PantryItemRepository.class, UserProfileRepository.class})
@Testcontainers
class PantryItemRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    PantryItemRepository items;

    @Autowired
    UserProfileRepository users;

    @Autowired
    JdbcClient jdbc;

    long brian;
    long sam;

    @BeforeEach
    void createOwners() {
        brian = users.save(new UserProfile("Brian")).getId();
        sam = users.save(new UserProfile("Sam")).getId();
    }

    private static PantryItem spread() {
        return PantryItem.builder("Hazelnut spread")
                .barcode("3017624010701")
                .ingredients("Sugar", "Palm oil", "Hazelnuts", "Skimmed milk powder")
                .allergens(Allergen.TREE_NUTS, Allergen.MILK)
                .nutrition(new NutritionFacts(Map.of(Nutrient.SUGARS, 56.3, Nutrient.FAT, 30.9)))
                .quantity(400, "g")
                .build();
    }

    @Test
    void saveAssignsId() {
        assertNotNull(items.save(brian, spread()).getId());
    }

    @Test
    void everyFieldRoundTrips() {
        long id = items.save(brian, spread()).getId();

        PantryItem loaded = items.findById(id).orElseThrow();

        assertEquals(id, loaded.getId());
        assertEquals("Hazelnut spread", loaded.getName());
        assertEquals("3017624010701", loaded.getBarcode());
        assertEquals(List.of("Sugar", "Palm oil", "Hazelnuts", "Skimmed milk powder"),
                loaded.getIngredients());   // label order preserved
        assertEquals(Set.of(Allergen.TREE_NUTS, Allergen.MILK), loaded.getDeclaredAllergens());
        assertEquals(spread().getNutrition(), loaded.getNutrition());
        assertEquals(400, loaded.getQuantity());
        assertEquals("g", loaded.getUnit());
    }

    @Test
    void minimalItemRoundTrips() {
        long id = items.save(brian, PantryItem.builder("Rice").quantity(1, "kg").build()).getId();

        PantryItem loaded = items.findById(id).orElseThrow();
        assertNull(loaded.getBarcode());
        assertTrue(loaded.getIngredients().isEmpty());
        assertTrue(loaded.getDeclaredAllergens().isEmpty());
        assertEquals(NutritionFacts.empty(), loaded.getNutrition());
    }

    @Test
    void columnsHoldTheDocumentedShapes() {
        long id = items.save(brian, spread()).getId();

        Map<String, Object> row = jdbc.sql("""
                        SELECT declared_allergens::text AS allergens, nutrition::text AS nutrition
                          FROM pantry_item WHERE id = :id
                        """)
                .param("id", id).query().singleRow();

        assertEquals("{TREE_NUTS,MILK}", row.get("allergens"));   // enum order
        assertEquals("{\"FAT\": 30.9, \"SUGARS\": 56.3}", row.get("nutrition"));
    }

    @Test
    void saveAgainUpdatesQuantity() {
        PantryItem item = items.save(brian, spread());
        item.consume(150);
        items.save(brian, item);

        assertEquals(250, items.findById(item.getId()).orElseThrow().getQuantity());
        assertEquals(1, items.findByUser(brian).size());
    }

    @Test
    void cannotUpdateThroughAnotherUsersId() {
        PantryItem item = items.save(brian, spread());
        item.setQuantity(0);

        assertThrows(IllegalStateException.class, () -> items.save(sam, item));
        assertEquals(400, items.findById(item.getId()).orElseThrow().getQuantity());
    }

    @Test
    void findByUserOnlyReturnsThatUsersItems() {
        items.save(brian, spread());
        items.save(brian, PantryItem.builder("Rice").quantity(1, "kg").build());
        items.save(sam, PantryItem.builder("Oats").quantity(500, "g").build());

        assertEquals(List.of("Hazelnut spread", "Rice"),
                items.findByUser(brian).stream().map(PantryItem::getName).toList());
        assertEquals(List.of("Oats"),
                items.findByUser(sam).stream().map(PantryItem::getName).toList());
    }

    @Test
    void findByIdAndUserHidesOtherUsersItems() {
        long id = items.save(brian, spread()).getId();

        assertTrue(items.findByIdAndUser(id, brian).isPresent());
        assertTrue(items.findByIdAndUser(id, sam).isEmpty());        // Sam can't see Brian's item
        assertTrue(items.findByIdAndUser(999_999, brian).isEmpty()); // nonexistent id
    }

    @Test
    void unknownOwnerIsRejected() {
        assertThrows(DataIntegrityViolationException.class,
                () -> items.save(999_999, spread()));
    }

    @Test
    void deletingTheUserDeletesTheirPantry() {
        long id = items.save(brian, spread()).getId();

        users.deleteById(brian);

        assertTrue(items.findById(id).isEmpty());   // ON DELETE CASCADE
    }

    @Test
    void deleteRemovesRow() {
        long id = items.save(brian, spread()).getId();

        assertTrue(items.deleteById(id));
        assertTrue(items.findById(id).isEmpty());
        assertFalse(items.deleteById(id));
    }
}
