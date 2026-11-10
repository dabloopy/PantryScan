package com.pantryscan.service.recipe;

import com.pantryscan.model.RecipeSummary;
import com.pantryscan.service.safety.SafetyVerdict;

import java.util.Objects;

/*
 One pantry search result plus our own safety verdict on it.

   recipe  -> the search card (what's used, what's missing, dislikes)
   verdict -> SafetyChecker's answer on the FULL recipe and the pantry
              labels behind it. FAIL results are kept so the page can say
              why; only PASS ever goes to the agent.

 A wrapper rather than a field on RecipeSummary: plain /api/recipes/search
 results have no verdict, and a null one there would be misleading.
 */
public record RecipeMatch(RecipeSummary recipe, SafetyVerdict verdict) {

    public RecipeMatch {
        Objects.requireNonNull(recipe, "recipe");
        Objects.requireNonNull(verdict, "verdict");
    }

    public boolean passed() {
        return verdict.passed();
    }
}