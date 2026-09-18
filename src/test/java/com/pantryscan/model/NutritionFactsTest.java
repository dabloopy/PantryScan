package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static com.pantryscan.model.Nutrient.*;
import static org.junit.jupiter.api.Assertions.*;

class NutritionFactsTest {

    @Test
    void presentNutrientIsReturned() {
        NutritionFacts facts = new NutritionFacts(Map.of(SUGARS, 12.5));

        assertEquals(12.5, facts.get(SUGARS).orElseThrow());
        assertTrue(facts.has(SUGARS));
    }

    @Test
    void missingNutrientIsUnknownNotZero() {
        NutritionFacts facts = new NutritionFacts(Map.of(SUGARS, 12.5));

        assertTrue(facts.get(FIBER).isEmpty());
        assertFalse(facts.has(FIBER));
    }

    @Test
    void hasAllRequiresEveryNutrient() {
        NutritionFacts facts = new NutritionFacts(Map.of(SUGARS, 1.0, FIBER, 2.0));

        assertTrue(facts.hasAll(SUGARS, FIBER));
        assertFalse(facts.hasAll(SUGARS, FIBER, PROTEIN));
    }

    @Test
    void isNotAffectedByLaterChangesToTheSourceMap() {
        Map<Nutrient, Double> source = new HashMap<>();
        source.put(PROTEIN, 8.0);
        NutritionFacts facts = new NutritionFacts(source);

        source.put(PROTEIN, 99.0);   // mutate the caller's map after construction

        assertEquals(8.0, facts.get(PROTEIN).orElseThrow());
    }

    @Test
    void emptyHasNothing() {
        assertFalse(NutritionFacts.empty().has(ENERGY_KCAL));
    }
}