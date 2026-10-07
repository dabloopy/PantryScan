package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class IngredientTextTest {

    @Test
    void normalisesCaseAccentsApostrophesAndSpaces() {
        assertEquals("creme fraiche", IngredientText.normalise("  Crème Fraîche "));
        assertEquals("jalapeno", IngredientText.normalise("JALAPEÑO"));
        assertEquals("baker's yeast", IngredientText.normalise("Baker’s yeast"));
    }

    @Test
    void handlesAlreadyDecomposedAccents() {
        // "e" + combining acute, as some sources send it
        assertEquals("puree", IngredientText.normalise("purée"));
    }

    @Test
    void nullIsEmpty() {
        assertEquals("", IngredientText.normalise(null));
    }

    @Test
    void sameAndMentionsIgnoreAccentsAndCase() {
        assertTrue(IngredientText.same("Jalapeño", "jalapeno"));
        assertTrue(IngredientText.mentions("2 diced JALAPEÑOS", "jalapeno"));
        assertFalse(IngredientText.same("jalapeno", "jalapenos"));
    }

    // The bug this class exists to prevent: two parts of the app disagreeing.
    @Test
    void recipePantryAndSafetyCheckAgreeOnAccents() {
        Recipe salsa = new Recipe("Salsa", List.of("Jalapeño", "Tomato"), List.of("Chop"), Set.of());
        PantryItem peppers = new PantryItem("Peppers", null, List.of("Jalapeno"), Set.of(),
                NutritionFacts.empty(), 1, "count");

        assertTrue(salsa.requires("jalapeno"));
        assertTrue(peppers.hasIngredient("jalapeño"));
        assertEquals(List.of("tomato"), salsa.missingFrom(List.of(peppers)));
        assertTrue(Restriction.dislike("jalapeno").isViolatedBy(
                new PantryItem("Salsa", null, List.of("Jalapeño"), Set.of(), NutritionFacts.empty(), 1, "count")));
    }

    @Test
    void recipeStillShowsTheOriginalSpelling() {
        Recipe r = new Recipe("Tart", List.of("Crème fraîche"), List.of("Bake"), Set.of());

        assertEquals(List.of("crème fraîche"), r.ingredients());
    }
}
