package com.pantryscan.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/*
 Reads and writes UserProfile rows in the user_profile table.

 Hand-written SQL through JdbcClient -- no ORM. The domain class stays plain
 Java; this class is the only place that knows the table's shape.

 restrictions column: the Set<Restriction> is flattened to a JSON array of
 {kind, value} pairs (see Restriction.kind()/value()/of()). Sorted before
 writing so the same profile always produces the same JSON.
 */
@Repository
public class UserProfileRepository {

    // One {kind, value} element of the JSONB array.
    record RestrictionRow(Restriction.Kind kind, String value) {
        static RestrictionRow from(Restriction r) {
            return new RestrictionRow(r.kind(), r.value());
        }

        Restriction toRestriction() {
            return Restriction.of(kind, value);
        }
    }

    private static final TypeReference<List<RestrictionRow>> ROWS = new TypeReference<>() {};
    private static final Comparator<RestrictionRow> ORDER =
            Comparator.comparing(RestrictionRow::kind).thenComparing(RestrictionRow::value);

    private final JdbcClient jdbc;
    private final ObjectMapper json = new ObjectMapper();

    public UserProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /*
     Insert if the profile has no id yet, otherwise update.
     On insert the generated id is assigned back onto the profile.
     Returns the same object for chaining.
     */
    public UserProfile save(UserProfile profile) {
        String restrictions = toJson(profile);
        if (profile.getId() == null) {
            long id = jdbc.sql("""
                            INSERT INTO user_profile (name, restrictions)
                            VALUES (:name, CAST(:restrictions AS jsonb))
                            RETURNING id
                            """)
                    .param("name", profile.getName())
                    .param("restrictions", restrictions)
                    .query(Long.class)
                    .single();
            profile.assignId(id);
        } else {
            int updated = jdbc.sql("""
                            UPDATE user_profile
                               SET name = :name, restrictions = CAST(:restrictions AS jsonb)
                             WHERE id = :id
                            """)
                    .param("id", profile.getId())
                    .param("name", profile.getName())
                    .param("restrictions", restrictions)
                    .update();
            if (updated == 0) {
                throw new IllegalStateException("no user_profile with id " + profile.getId());
            }
        }
        return profile;
    }

    public Optional<UserProfile> findById(long id) {
        return jdbc.sql("SELECT id, name, restrictions FROM user_profile WHERE id = :id")
                .param("id", id)
                .query(rowMapper())
                .optional();
    }

    public List<UserProfile> findAll() {
        return jdbc.sql("SELECT id, name, restrictions FROM user_profile ORDER BY id")
                .query(rowMapper())
                .list();
    }

    // true if a row was deleted. Cascades to the user's pantry_item rows.
    public boolean deleteById(long id) {
        return jdbc.sql("DELETE FROM user_profile WHERE id = :id")
                .param("id", id)
                .update() > 0;
    }

    // --- mapping ---

    private RowMapper<UserProfile> rowMapper() {
        return (rs, rowNum) -> {
            UserProfile profile = new UserProfile(rs.getString("name"));
            profile.assignId(rs.getLong("id"));
            for (RestrictionRow row : fromJson(rs.getString("restrictions"))) {
                profile.add(row.toRestriction());
            }
            return profile;
        };
    }

    private String toJson(UserProfile profile) {
        List<RestrictionRow> rows = profile.getRestrictions().stream()
                .map(RestrictionRow::from)
                .sorted(ORDER)
                .toList();
        try {
            return json.writeValueAsString(rows);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not serialise restrictions", e);
        }
    }

    private List<RestrictionRow> fromJson(String text) {
        try {
            return json.readValue(text, ROWS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("bad restrictions JSON: " + text, e);
        }
    }
}
