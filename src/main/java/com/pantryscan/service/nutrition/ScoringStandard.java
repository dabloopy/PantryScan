package com.pantryscan.service.nutrition;

import com.pantryscan.model.NutritionFacts;
import java.util.Optional;

/*
 One nutrition rating system. Optional.empty() means "this standard can't be
 computed from the data available" — never a guess.
 Adding a second standard (e.g. a US one later) = one new class implementing
 this; nothing else changes.
 */
public interface ScoringStandard {
    String name();
    Optional<NutritionRating> score(NutritionFacts facts);
}