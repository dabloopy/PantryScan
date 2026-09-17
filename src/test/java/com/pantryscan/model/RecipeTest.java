package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RecipeTest {

    private static PantryItem item(String name, String... ingredients) {
        return new PantryItem(name, null, List.of(ingredients), Set.of(),
                NutritionFacts.empty(), 1, "count");
    }

    private static Recipe omelette() {
        return new Recipe("Omelette",
                List.of("Eggs", "Butter", "Salt"),
                List.of("Beat eggs", "Melt butter", "Cook"),
                Set.of("Breakfast", "Quick"));
    }

    @Test
    void normalisesIngredientsAndTags() {
        Recipe r = omelette();

        assertTrue(r.requires("eggs"));
        assertTrue(r.requires("BUTTER"));
        assertTrue(r.hasTag("breakfast"));
        assertFalse(r.hasTag("dinner"));
    }

    @Test
    void reportsMissingIngredients() {
        List<PantryItem> pantry = List.of(item("Eggs", "Eggs"), item("Salt", "Sea salt"));

        assertEquals(List.of("butter"), omelette().missingFrom(pantry));
    }

    @Test
    void nothingMissingWhenPantryHasEverything() {
        List<PantryItem> pantry = List.of(
                item("Eggs", "Eggs"), item("Butter", "Butter"), item("Salt", "Salt"));

        assertTrue(omelette().missingFrom(pantry).isEmpty());
    }

    @Test
    void collectionsAreImmutable() {
        assertThrows(UnsupportedOperationException.class,
                () -> omelette().ingredients().add("cheese"));
        assertThrows(UnsupportedOperationException.class,
                () -> omelette().tags().add("lunch"));
    }

    @Test
    void requiresAtLeastOneIngredient() {
        assertThrows(IllegalArgumentException.class,
                () -> new Recipe("Air", List.of(), List.of(), Set.of()));
    }
}