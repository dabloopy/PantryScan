package com.pantryscan.model;

import java.util.List;

/*
 The full recipe a user opens from a search result: ingredient lines as
 written ("1 tbsp butter") and the steps in order.
 - Comes from Spoonacular (see SpoonacularMapper)
 */
public record RecipeDetails(long id, String title, String image, Integer readyInMinutes,
                            Integer servings, String sourceUrl,
                            List<String> ingredients, List<String> steps) {

    public RecipeDetails {
        ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}