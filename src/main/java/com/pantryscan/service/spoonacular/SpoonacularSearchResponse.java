package com.pantryscan.service.spoonacular;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Mirror of the Spoonacular /recipes/complexSearch response. Dumb data, no
 * logic: Jackson fills it in, SpoonacularMapper turns it into RecipeSummary.
 * <p>
 * The used/missed lists are only present because we ask for
 * fillIngredients=true; readyInMinutes needs addRecipeInformation=true.
 * <p>
 * ignoreUnknown = true on every level: Spoonacular returns far more fields
 * than we read. See https://spoonacular.com/food-api/docs#Search-Recipes-Complex
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpoonacularSearchResponse(
        List<Result> results,
        int totalResults
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(
            long id,
            String title,
            String image,
            Integer readyInMinutes,
            List<Ingredient> usedIngredients,
            List<Ingredient> missedIngredients
    ) {}

    // "name" is the plain ingredient ("butter"); "original" is the recipe line.
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ingredient(String name, String original) {}
}