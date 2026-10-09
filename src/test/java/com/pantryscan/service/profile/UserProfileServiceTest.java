package com.pantryscan.service.profile;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.repository.UserProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/*
 Saving a user's allergies, diets, and dislikes, against a real Postgres
 (Docker required, same as UserProfileRepositoryTest). Each test runs in a
 rolled-back transaction, so tests can't see each other's rows.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({UserProfileService.class, UserProfileRepository.class})
@Testcontainers
class UserProfileServiceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    UserProfileService service;

    @Test
    void createSavesProfileWithNoRestrictions() {
        UserProfile p = service.create("Justin");

        assertNotNull(p.getId());
        UserProfile loaded = service.get(p.getId());
        assertEquals("Justin", loaded.getName());
        assertTrue(loaded.getRestrictions().isEmpty());
    }

    @Test
    void createRejectsBlankName() {
        assertThrows(IllegalArgumentException.class, () -> service.create("  "));
    }

    @Test
    void getUnknownIdThrowsNotFound() {
        ProfileNotFoundException e =
                assertThrows(ProfileNotFoundException.class, () -> service.get(-1));
        assertEquals(-1, e.getId());
    }

    @Test
    void listReturnsCreatedProfiles() {
        long a = service.create("A").getId();
        long b = service.create("B").getId();

        assertTrue(service.list().stream().map(UserProfile::getId).toList()
                .containsAll(Set.of(a, b)));
    }

    @Test
    void renameIsSaved() {
        long id = service.create("Old").getId();

        service.rename(id, "  New ");

        assertEquals("New", service.get(id).getName());
    }

    @Test
    void updatePreferencesSavesAllThreeKinds() {
        long id = service.create("Justin").getId();

        service.updatePreferences(id,
                Set.of(Allergen.PEANUTS, Allergen.MILK),
                Set.of(DietType.VEGETARIAN),
                Set.of("cilantro"));

        assertEquals(Set.of(
                Restriction.allergy(Allergen.PEANUTS),
                Restriction.allergy(Allergen.MILK),
                Restriction.diet(DietType.VEGETARIAN),
                Restriction.dislike("cilantro")), service.get(id).getRestrictions());
    }

    @Test
    void updatePreferencesReplacesPreviousOnes() {
        long id = service.create("Justin").getId();
        service.updatePreferences(id, Set.of(Allergen.PEANUTS),
                Set.of(DietType.VEGAN), Set.of("olives"));

        service.updatePreferences(id, Set.of(Allergen.EGGS), Set.of(), Set.of());

        assertEquals(Set.of(Restriction.allergy(Allergen.EGGS)),
                service.get(id).getRestrictions());
    }

    @Test
    void updatePreferencesWithEmptySetsClearsEverything() {
        long id = service.create("Justin").getId();
        service.updatePreferences(id, Set.of(Allergen.PEANUTS),
                Set.of(DietType.VEGAN), Set.of("olives"));

        service.updatePreferences(id, Set.of(), Set.of(), Set.of());

        assertTrue(service.get(id).getRestrictions().isEmpty());
    }

    @Test
    void dislikesSkipBlanksAndCollapseCaseAndSpaces() {
        long id = service.create("Justin").getId();
        Set<String> dislikes = new HashSet<>(Set.of("Cilantro", " cilantro ", "", "   "));
        dislikes.add(null);

        service.updatePreferences(id, Set.of(), Set.of(), dislikes);

        assertEquals(Set.of(Restriction.dislike("cilantro")),
                service.get(id).getRestrictions());
    }

    @Test
    void dislikesCollapseAccentsAndApostrophes() {
        long id = service.create("Justin").getId();

        service.updatePreferences(id, Set.of(), Set.of(),
                Set.of("Jalapeño", " jalapeno", "JALAPEÑO", "baker’s yeast", "baker's yeast"));

        Set<Restriction> saved = service.get(id).getRestrictions();
        assertEquals(Set.of(Restriction.dislike("jalapeno"), Restriction.dislike("baker's yeast")),
                saved);
        assertEquals(Set.of("jalapeno", "baker's yeast"),
                saved.stream().map(Restriction::value).collect(Collectors.toSet()));
    }

    @Test
    void updatePreferencesOnUnknownIdThrowsNotFound() {
        assertThrows(ProfileNotFoundException.class,
                () -> service.updatePreferences(-1, Set.of(), Set.of(), Set.of()));
    }

    @Test
    void deleteRemovesProfile() {
        long id = service.create("Gone").getId();

        service.delete(id);

        assertThrows(ProfileNotFoundException.class, () -> service.get(id));
    }

    @Test
    void deleteUnknownIdThrowsNotFound() {
        assertThrows(ProfileNotFoundException.class, () -> service.delete(-1));
    }
}
