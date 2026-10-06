package com.pantryscan.service.nutrition;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsMapper;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class NutriScoreStandardTest {

    private final NutriScoreStandard nutriScore = new NutriScoreStandard();

    /** Build facts from alternating (Nutrient, value) pairs. */
    private static NutritionFacts facts(Object... pairs) {
        Map<Nutrient, Double> m = new EnumMap<>(Nutrient.class);
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((Nutrient) pairs[i], ((Number) pairs[i + 1]).doubleValue());
        }
        return new NutritionFacts(m);
    }

    /** The four negatives, nothing else. */
    private static NutritionFacts negatives(double kj, double sugars, double satFat, double salt) {
        return facts(Nutrient.ENERGY_KJ, kj, Nutrient.SUGARS, sugars,
                     Nutrient.SATURATED_FAT, satFat, Nutrient.SALT, salt);
    }

    /** Real-world answer key: OFF reports Nutella as Nutri-Score E. */
    @Test
    void nutellaScoresE() throws IOException {
        OpenFoodFactsResponse response = new ObjectMapper().readValue(
                getClass().getResourceAsStream("/openfoodfacts/nutella.json"),
                OpenFoodFactsResponse.class);
        PantryItem nutella = OpenFoodFactsMapper.toPantryItem("3017620422003", response.product());

        NutritionRating rating = nutriScore.score(nutella.getNutrition()).orElseThrow();

        // energy 2252→6, sat fat 10.6→10, sugars 56.3→15, salt 0.107→0  = N 31
        // N>=11 so protein ignored; fibre 0→0, fruit/veg 13%→0        = 31
        assertEquals(31, rating.points());
        assertEquals('E', rating.grade());
    }

    @Test
    void missingNegativeComponentMeansNoScore() {
        NutritionFacts noSugar = facts(Nutrient.ENERGY_KJ, 1000, Nutrient.SATURATED_FAT, 2, Nutrient.SALT, 0.5);
        assertEquals(Optional.empty(), nutriScore.score(noSugar));
        assertEquals(Optional.empty(), nutriScore.score(NutritionFacts.empty()));
    }

    @Test
    void missingPositiveComponentsScoreAsZeroNotUnknown() {
        // Only negatives present → still scores, positives contribute 0.
        NutritionRating rating = nutriScore.score(negatives(100, 1, 0.5, 0.1)).orElseThrow();
        assertEquals(0, rating.points());
        assertEquals('B', rating.grade());
    }

    @Test
    void thresholdsAreStrictlyGreaterThan() {
        // Exactly on a threshold earns no point; just over does.
        assertEquals(0, nutriScore.score(negatives(335, 0, 0, 0)).orElseThrow().points());
        assertEquals(1, nutriScore.score(negatives(335.1, 0, 0, 0)).orElseThrow().points());
    }

    @Test
    void kcalIsConvertedWhenKjIsMissing() {
        // 539 kcal × 4.184 = 2255 kJ → 6 points, same as Nutella's 2252 kJ
        NutritionFacts kcalOnly = facts(Nutrient.ENERGY_KCAL, 539, Nutrient.SUGARS, 0,
                                        Nutrient.SATURATED_FAT, 0, Nutrient.SALT, 0);
        assertEquals(6, nutriScore.score(kcalOnly).orElseThrow().points());
    }

    @Test
    void sodiumIsConvertedWhenSaltIsMissing() {
        // 0.5 g sodium × 2.5 = 1.25 g salt → >1.2 → 6 points
        NutritionFacts sodiumOnly = facts(Nutrient.ENERGY_KJ, 0, Nutrient.SUGARS, 0,
                                          Nutrient.SATURATED_FAT, 0, Nutrient.SODIUM, 0.5);
        assertEquals(6, nutriScore.score(sodiumOnly).orElseThrow().points());
    }

    @Test
    void proteinCountsOnlyWhenNegativesAreBelowEleven() {
        // Energy 3400 kJ → 10 points. Salt 0.1 → 0 (N = 10) vs 0.3 → 1 (N = 11).
        // Protein 20 g → 7 points, counted only in the first case.
        NutritionFacts n10 = facts(Nutrient.ENERGY_KJ, 3400, Nutrient.SUGARS, 0, Nutrient.SATURATED_FAT, 0,
                                   Nutrient.SALT, 0.1, Nutrient.PROTEIN, 20);
        NutritionFacts n11 = facts(Nutrient.ENERGY_KJ, 3400, Nutrient.SUGARS, 0, Nutrient.SATURATED_FAT, 0,
                                   Nutrient.SALT, 0.3, Nutrient.PROTEIN, 20);

        assertEquals(10 - 7, nutriScore.score(n10).orElseThrow().points()); // protein subtracted
        assertEquals(11,     nutriScore.score(n11).orElseThrow().points()); // protein ignored
    }

    @Test
    void gradeBands() {
        assertEquals('A', grade(negatives(0, 0, 0, 0), Nutrient.FIBER, 10));   // 0 - 5 = -5
        assertEquals('B', grade(negatives(0, 0, 0, 0)));                       // 0
        assertEquals('C', grade(negatives(1005.1, 0, 0, 0)));                  // energy 3
        assertEquals('D', grade(negatives(0, 37.1, 0, 0)));                    // sugars 11
        assertEquals('E', grade(negatives(0, 0, 0, 4.1)));                     // salt 20
    }

    private char grade(NutritionFacts base, Object... extra) {
        Map<Nutrient, Double> m = new EnumMap<>(base.values());
        for (int i = 0; i < extra.length; i += 2) {
            m.put((Nutrient) extra[i], ((Number) extra[i + 1]).doubleValue());
        }
        return nutriScore.score(new NutritionFacts(m)).orElseThrow().grade();
    }
}