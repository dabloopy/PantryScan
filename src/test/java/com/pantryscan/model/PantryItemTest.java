package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PantryItemTest {

    private PantryItem chocolateSpread() {
        return new PantryItem(
                "Hazelnut spread",
                "3017624010701",
                List.of("Sugar", "Palm oil", "Hazelnuts", "Skimmed milk powder", "Whey powder"),
                Set.of(Allergen.MILK, Allergen.TREE_NUTS),
                NutritionFacts.empty(),
                400,
                "g");
    }

    @Test
    void detectsDeclaredAllergen() {
        assertTrue(chocolateSpread().contains(Allergen.MILK));
    }

    @Test
    void detectsAllergenHiddenInIngredientsEvenIfNotDeclared() {
        PantryItem item = new PantryItem("Mystery bar", null,
                List.of("Sugar", "Whey powder"), Set.of(), NutritionFacts.empty(), 1, "count");

        assertTrue(item.contains(Allergen.MILK));   // "whey" keyword, no declaration
        assertFalse(item.contains(Allergen.FISH));
    }

    @Test
    void findsIngredientsCaseInsensitively() {
        assertTrue(chocolateSpread().hasIngredient("palm OIL"));
        assertFalse(chocolateSpread().hasIngredient("peanuts"));
    }

    @Test
    void consumeReducesQuantityAndClampsAtZero() {
        PantryItem item = chocolateSpread();
        item.consume(150);
        assertEquals(250, item.getQuantity());

        item.consume(1000);
        assertEquals(0, item.getQuantity());
        assertTrue(item.isEmpty());
    }

    @Test
    void rejectsNegativeQuantity() {
        assertThrows(IllegalArgumentException.class, () -> new PantryItem("x", null,
                List.of("a"), Set.of(), NutritionFacts.empty(), -1, "g"));
    }

    @Test
    void returnedCollectionsAreCopies() {
        PantryItem item = chocolateSpread();

        assertThrows(UnsupportedOperationException.class,
                () -> item.getIngredients().add("Peanuts"));
        assertThrows(UnsupportedOperationException.class,
                () -> item.getDeclaredAllergens().add(Allergen.PEANUTS));
    }

    @Test
    void isNotAffectedByChangesToTheCallersList() {
        List<String> ingredients = new ArrayList<>(List.of("Rice"));
        PantryItem item = new PantryItem("Rice", null, ingredients, Set.of(),
                NutritionFacts.empty(), 1, "kg");

        ingredients.add("Peanuts");   // mutate after construction

        assertFalse(item.hasIngredient("peanuts"));
    }
}