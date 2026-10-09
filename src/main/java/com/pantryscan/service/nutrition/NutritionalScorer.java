package com.pantryscan.service.nutrition;

import com.pantryscan.model.NutritionFacts;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Runs every registered standard against a food. Today that's Nutri-Score; later, more. */
@Service
public class NutritionalScorer {

    private final List<ScoringStandard> standards;

    public NutritionalScorer() {
        this(List.of(new NutriScoreStandard()));
    }

    // Package-private: tests pass their own standards.
    NutritionalScorer(List<ScoringStandard> standards) {
        this.standards = List.copyOf(standards);
    }

    /**
     * Scores the given nutrition facts using all registered nutrition standards.
     *  One entry per standard that could be computed. 
     *  Empty list = no standard had enough data.
     * 
     * @param facts The nutrition facts to score.
     * @return A list of NutritionRating objects, one for each standard that could be computed.
     */
    public List<NutritionRating> score(NutritionFacts facts) {
        return standards.stream()
                .map(s -> s.score(facts)).flatMap(Optional::stream).toList();
    }
}