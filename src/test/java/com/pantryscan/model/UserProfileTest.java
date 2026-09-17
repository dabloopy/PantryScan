package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class UserProfileTest {

    private static PantryItem item(String name, List<String> ingredients, Set<Allergen> declared) {
        return new PantryItem(name, null, ingredients, declared, NutritionFacts.empty(), 1, "count");
    }

    @Test
    void duplicateRestrictionsCollapse() {
        UserProfile profile = new UserProfile("Brian");
        profile.add(Restriction.allergy(Allergen.PEANUTS));
        profile.add(Restriction.allergy(Allergen.PEANUTS));

        assertEquals(1, profile.getRestrictions().size());
    }

    @Test
    void splitsHardAndSoft() {
        UserProfile profile = new UserProfile("Brian");
        profile.add(Restriction.allergy(Allergen.MILK));
        profile.add(Restriction.diet(DietType.VEGETARIAN));
        profile.add(Restriction.dislike("cilantro"));

        assertEquals(2, profile.getHardRestrictions().size());
        assertEquals(1, profile.getSoftRestrictions().size());
    }

    @Test
    void forbidsOnlyOnHardViolations() {
        UserProfile profile = new UserProfile("Brian");
        profile.add(Restriction.allergy(Allergen.PEANUTS));
        profile.add(Restriction.dislike("onion"));

        PantryItem peanutBar = item("Bar", List.of("Peanuts", "Honey"), Set.of(Allergen.PEANUTS));
        PantryItem onionSoup = item("Soup", List.of("Onion", "Broth"), Set.of());
        PantryItem rice = item("Rice", List.of("Rice"), Set.of());

        assertTrue(profile.forbids(peanutBar));    // hard rule violated
        assertFalse(profile.forbids(onionSoup));   // only a soft rule violated
        assertFalse(profile.forbids(rice));
    }

    @Test
    void removeWorksByValue() {
        UserProfile profile = new UserProfile("Brian");
        profile.add(Restriction.diet(DietType.VEGAN));
        profile.remove(Restriction.diet(DietType.VEGAN));   // a new but equal object

        assertTrue(profile.getRestrictions().isEmpty());
    }

    @Test
    void returnedSetIsACopy() {
        UserProfile profile = new UserProfile("Brian");
        profile.add(Restriction.dislike("kale"));

        assertThrows(UnsupportedOperationException.class,
                () -> profile.getRestrictions().add(Restriction.dislike("beets")));
        assertEquals(1, profile.getRestrictions().size());
    }

    @Test
    void nameIsRequired() {
        assertThrows(IllegalArgumentException.class, () -> new UserProfile(" "));
    }
}