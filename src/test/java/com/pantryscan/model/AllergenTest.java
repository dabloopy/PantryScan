package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllergenTest {

    @Test
    void findsHiddenMilkIngredients() {
        // "whey" is milk-derived but the word "milk" never appears
        assertTrue(Allergen.MILK.appearsIn("Sugar, cocoa butter, whey powder, emulsifier"));
    }

    @Test
    void isCaseInsensitive() {
        assertTrue(Allergen.PEANUTS.appearsIn("Roasted PEANUTS, salt"));
    }

    @Test
    void doesNotMatchUnrelatedText() {
        assertFalse(Allergen.FISH.appearsIn("Rolled oats, honey, almonds"));
    }

    @Test
    void nullTextIsSafe() {
        assertFalse(Allergen.SESAME.appearsIn(null));
    }
}