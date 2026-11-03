package com.pantryscan.model;

import java.util.List;

/*
 One search result: enough to show a recipe card and say what's missing.
 - Comes from Spoonacular (see SpoonacularMapper), not the Recipe record:
   Recipe has no id/image/missing list, and search results have no steps.

   usedIngredients     -> recipe ingredients the user already has (plain names)
   missedIngredients   -> what they'd need to buy (plain names)
   ingredientLines     -> used + missed as the recipe writes them. Spoonacular's
                          plain names are auto-parsed and can lose words:
                          "1 cup bread crumbs or corn meal" -> name "corn meal",
                          so dislike checks read these lines too.
   dislikedIngredients -> the user's dislikes this recipe contains (soft:
                          it's ranked lower, never removed). Empty until
                          RecipeSearchService fills it in.
 */
public record RecipeSummary(long id, String title, String image, Integer readyInMinutes,
                            List<String> usedIngredients, List<String> missedIngredients,
                            List<String> ingredientLines, List<String> dislikedIngredients) {

    // immutable copies; a missing list from the API becomes an empty one
    public RecipeSummary {
        usedIngredients = copy(usedIngredients);
        missedIngredients = copy(missedIngredients);
        ingredientLines = copy(ingredientLines);
        dislikedIngredients = copy(dislikedIngredients);
    }

    // same recipe, with the dislikes it contains marked
    public RecipeSummary withDisliked(List<String> disliked) {
        return new RecipeSummary(id, title, image, readyInMinutes,
                usedIngredients, missedIngredients, ingredientLines, disliked);
    }

    private static List<String> copy(List<String> list) {
        return list == null ? List.of() : List.copyOf(list);
    }
}