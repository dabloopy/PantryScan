package com.pantryscan.repository;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/*
 Round-trips UserProfile through a real Postgres (Docker required, same as
 PantryScanApplicationTests).

 @JdbcTest loads only the DB slice (DataSource, Flyway, JdbcClient), not the
 web layer, and wraps each test in a transaction that is rolled back -- so
 tests can't see each other's rows.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(UserProfileRepository.class)
@Testcontainers
class UserProfileRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UserProfileRepository repo;

    @Autowired
    JdbcClient jdbc;

    private static UserProfile brian() {
        UserProfile p = new UserProfile("Brian");
        p.add(Restriction.allergy(Allergen.PEANUTS));
        p.add(Restriction.diet(DietType.VEGAN));
        p.add(Restriction.dislike("Cilantro"));
        return p;
    }

    @Test
    void saveAssignsId() {
        UserProfile p = repo.save(brian());
        assertNotNull(p.getId());
    }

    @Test
    void savedProfileComesBackEqual() {
        long id = repo.save(brian()).getId();

        UserProfile loaded = repo.findById(id).orElseThrow();

        assertEquals(id, loaded.getId());
        assertEquals("Brian", loaded.getName());
        assertEquals(Set.of(
                Restriction.allergy(Allergen.PEANUTS),
                Restriction.diet(DietType.VEGAN),
                Restriction.dislike("cilantro")), loaded.getRestrictions());
    }

    @Test
    void profileWithNoRestrictionsRoundTrips() {
        long id = repo.save(new UserProfile("Empty")).getId();
        assertTrue(repo.findById(id).orElseThrow().getRestrictions().isEmpty());
    }

    @Test
    void restrictionsAreStoredAsKindValuePairs() {
        long id = repo.save(brian()).getId();

        String stored = jdbc.sql("SELECT restrictions::text FROM user_profile WHERE id = :id")
                .param("id", id).query(String.class).single();

        // Sorted by kind, then value -- the shape documented in V1.
        assertEquals("[{\"kind\": \"ALLERGEN\", \"value\": \"PEANUTS\"}, "
                + "{\"kind\": \"DIET\", \"value\": \"VEGAN\"}, "
                + "{\"kind\": \"DISLIKE\", \"value\": \"cilantro\"}]", stored);
    }

    @Test
    void saveAgainUpdatesInsteadOfInserting() {
        UserProfile p = repo.save(brian());
        p.setName("Brian L");
        p.remove(Restriction.diet(DietType.VEGAN));
        repo.save(p);

        UserProfile loaded = repo.findById(p.getId()).orElseThrow();
        assertEquals("Brian L", loaded.getName());
        assertEquals(2, loaded.getRestrictions().size());
        assertEquals(1, repo.findAll().size());
    }

    @Test
    void findByIdMissingIsEmpty() {
        assertTrue(repo.findById(999_999).isEmpty());
    }

    @Test
    void findAllReturnsInIdOrder() {
        repo.save(new UserProfile("A"));
        repo.save(new UserProfile("B"));

        assertEquals(java.util.List.of("A", "B"),
                repo.findAll().stream().map(UserProfile::getName).toList());
    }

    @Test
    void deleteRemovesRow() {
        long id = repo.save(brian()).getId();

        assertTrue(repo.deleteById(id));
        assertTrue(repo.findById(id).isEmpty());
        assertFalse(repo.deleteById(id));
    }
}
