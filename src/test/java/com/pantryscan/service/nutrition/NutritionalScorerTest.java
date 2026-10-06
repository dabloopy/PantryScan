package com.pantryscan.service.nutrition;

import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class NutritionalScorerTest {

    // Enough for Nutri-Score to compute: the four negatives.
    private static final NutritionFacts COMPLETE = new NutritionFacts(Map.of(
            Nutrient.ENERGY_KJ, 1000.0, Nutrient.SUGARS, 5.0,
            Nutrient.SATURATED_FAT, 2.0, Nutrient.SALT, 0.5));

    /** Default wiring: one standard, Nutri-Score. */
    @Test
    void defaultScorerRunsNutriScore() {
        List<NutritionRating> scores = new NutritionalScorer().score(COMPLETE);

        assertEquals(1, scores.size());
        assertEquals("Nutri-Score 2023", scores.get(0).standard());
    }

    /** "If the data is incomplete, we say so instead of guessing" → empty list, no exception. */
    @Test
    void incompleteDataGivesNoScores() {
        assertTrue(new NutritionalScorer().score(NutritionFacts.empty()).isEmpty());
    }

    /**
     * "Set up so we can add a second standard later": a second standard is
     * just another entry in the list, and one that can't compute is dropped
     * while the others still report.
     */
    @Test
    void runsEveryStandardAndDropsTheOnesThatCannotCompute() {
        ScoringStandard alwaysB = standard("Fake-B", 1, 'B');
        ScoringStandard neverComputes = new ScoringStandard() {
            @Override public String name() { return "Needs-data-we-lack"; }
            @Override public Optional<NutritionRating> score(NutritionFacts facts) { return Optional.empty(); }
        };

        NutritionalScorer scorer = new NutritionalScorer(List.of(new NutriScoreStandard(), alwaysB, neverComputes));
        List<NutritionRating> scores = scorer.score(COMPLETE);

        assertEquals(List.of("Nutri-Score 2023", "Fake-B"),
                scores.stream().map(NutritionRating::standard).toList());
    }

    private static ScoringStandard standard(String name, int points, char grade) {
        return new ScoringStandard() {
            @Override public String name() { return name; }
            @Override public Optional<NutritionRating> score(NutritionFacts facts) {
                return Optional.of(new NutritionRating(name, points, grade));
            }
        };
    }
}