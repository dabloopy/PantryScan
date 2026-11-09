package com.pantryscan.service.recipe;

import java.util.List;

/*
 What a search from the user's pantry returns.

   recipes -> every result with its verdict: PASS first, then fewest
              dislikes, then fewest missing ingredients, then title
   skipped -> pantry items left out of the search because they break an
              allergy or diet (same as RecipeSearchResult.skipped)

 passing() is the only list the agent (Sprint 6) should ever see.
 The web layer flattens this for JSON (see PantryRecipeResponse).
 */
public record PantryRecipeResult(List<RecipeMatch> recipes, List<RecipeSearchResult.Skipped> skipped) {

    public PantryRecipeResult {
        recipes = List.copyOf(recipes);
        skipped = List.copyOf(skipped);
    }

    static PantryRecipeResult empty() {
        return new PantryRecipeResult(List.of(), List.of());
    }

    public List<RecipeMatch> passing() {
        return recipes.stream().filter(RecipeMatch::passed).toList();
    }
}