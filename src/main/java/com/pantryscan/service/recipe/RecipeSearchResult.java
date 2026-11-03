package com.pantryscan.service.recipe;

import com.pantryscan.model.RecipeSummary;

import java.util.List;

/*
 What a recipe search returns:
   recipes -> ranked results (see RecipeSearchService)
   skipped -> ingredients left out of the search because they break the
              profile's allergies or diets, and why. Without this a single
              conflicting ingredient ("butter" for a milk allergy) makes
              Spoonacular return nothing, and the user wouldn't know why.

 JSON: {"recipes": [...], "skipped": [{"ingredient": "butter",
        "reason": "contains milk ('butter')", "rule": "allergic to milk"}]}
 */
public record RecipeSearchResult(List<RecipeSummary> recipes, List<Skipped> skipped) {

    public RecipeSearchResult {
        recipes = List.copyOf(recipes);
        skipped = List.copyOf(skipped);
    }

    /*
     ingredient -> as searched (cleaned)
     reason     -> the evidence, from Violation.detail()
     rule       -> the restriction it breaks, from Restriction.describe()
     */
    public record Skipped(String ingredient, String reason, String rule) {}
}
