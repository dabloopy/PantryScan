package com.pantryscan.service.spoonacular;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Mirror of the Spoonacular /recipes/{id}/information response. Dumb data,
 * no logic: SpoonacularMapper turns it into RecipeDetails.
 * <p>
 * analyzedInstructions is a list of sections (most recipes have one, unnamed),
 * each with numbered steps.
 * See https://spoonacular.com/food-api/docs#Get-Recipe-Information
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpoonacularRecipeResponse(
        long id,
        String title,
        String image,
        Integer readyInMinutes,
        Integer servings,
        String sourceUrl,
        List<Ingredient> extendedIngredients,
        List<Instructions> analyzedInstructions
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Ingredient(String name, String original) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Instructions(String name, List<Step> steps) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Step(int number, String step) {}
}