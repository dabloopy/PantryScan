package com.pantryscan.web.api;

import com.pantryscan.model.DietType;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.Violation;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.recipe.PantryRecipeResult;
import com.pantryscan.service.recipe.RecipeMatch;
import com.pantryscan.service.recipe.RecipeNotFoundException;
import com.pantryscan.service.recipe.RecipeSearchResult;
import com.pantryscan.service.recipe.RecipeSearchService;
import com.pantryscan.service.safety.SafetyVerdict;
import com.pantryscan.service.spoonacular.SpoonacularException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 The recipe JSON endpoints and their error shapes. RecipeSearchService is
 mocked. Both exception handlers load (@WebMvcTest picks up every
 @ControllerAdvice), so the 502 test also proves RecipeApiExceptionHandler
 wins over ApiExceptionHandler's catch-all.
 */
@WebMvcTest(RecipeApiController.class)
class RecipeApiControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean RecipeSearchService recipes;

    private static RecipeSearchResult empty() {
        return new RecipeSearchResult(List.of(), List.of());
    }

    @Test
    void searchReturnsRecipesAndSkippedAsJson() throws Exception {
        when(recipes.search(List.of("egg", "butter"), 1L)).thenReturn(new RecipeSearchResult(
                List.of(new RecipeSummary(716429, "Fried Rice with Egg", "https://img/x.jpg", 20,
                        List.of("egg", "rice"), List.of("green onions"),
                        List.of("2 eggs", "2 cups cooked rice", "2 green onions, sliced"),
                        List.of("cilantro"))),
                List.of(new RecipeSearchResult.Skipped("butter", "contains milk ('butter')", "allergic to milk"))));

        mvc.perform(get("/api/recipes/search").param("ingredients", "egg,butter").param("profileId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipes[0].id").value(716429))
                .andExpect(jsonPath("$.recipes[0].title").value("Fried Rice with Egg"))
                .andExpect(jsonPath("$.recipes[0].readyInMinutes").value(20))
                .andExpect(jsonPath("$.recipes[0].missedIngredients[0]").value("green onions"))
                .andExpect(jsonPath("$.recipes[0].ingredientLines[2]").value("2 green onions, sliced"))
                .andExpect(jsonPath("$.recipes[0].dislikedIngredients[0]").value("cilantro"))
                .andExpect(jsonPath("$.skipped[0].ingredient").value("butter"))
                .andExpect(jsonPath("$.skipped[0].reason").value("contains milk ('butter')"))
                .andExpect(jsonPath("$.skipped[0].rule").value("allergic to milk"));
    }

    /** "egg,rice" arrives as a two-item list; profileId is optional. */
    @Test
    void searchSplitsIngredientsAndProfileIsOptional() throws Exception {
        when(recipes.search(anyList(), any())).thenReturn(empty());

        mvc.perform(get("/api/recipes/search").param("ingredients", "egg,rice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipes").isEmpty())
                .andExpect(jsonPath("$.skipped").isEmpty());

        verify(recipes).search(List.of("egg", "rice"), null);
    }

    @Test
    void noIngredientsIs400() throws Exception {
        when(recipes.search(isNull(), any())).thenThrow(new IllegalArgumentException("at least one ingredient is required"));

        mvc.perform(get("/api/recipes/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("at least one ingredient is required"));
    }

    @Test
    void nonNumericProfileIdIs400() throws Exception {
        mvc.perform(get("/api/recipes/search").param("ingredients", "egg").param("profileId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("profileId must be a number"));
    }

    @Test
    void unknownProfileIs404() throws Exception {
        when(recipes.search(anyList(), any())).thenThrow(new ProfileNotFoundException(9L));

        mvc.perform(get("/api/recipes/search").param("ingredients", "egg").param("profileId", "9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void spoonacularFailureIs502() throws Exception {
        when(recipes.search(anyList(), any())).thenThrow(new SpoonacularException("Spoonacular's daily quota is used up"));

        mvc.perform(get("/api/recipes/search").param("ingredients", "egg"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("recipe search is unavailable: Spoonacular's daily quota is used up"));
    }

    @Test
    void getReturnsRecipeDetails() throws Exception {
        when(recipes.get(716429L)).thenReturn(new RecipeDetails(716429, "Fried Rice with Egg", null, 20, 2,
                "https://example.com", List.of("2 eggs"), List.of("Scramble the eggs.")));

        mvc.perform(get("/api/recipes/716429"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servings").value(2))
                .andExpect(jsonPath("$.ingredients[0]").value("2 eggs"))
                .andExpect(jsonPath("$.steps[0]").value("Scramble the eggs."));
    }

    /** Found in manual testing: this used to be a 500. */
    @Test
    void nonNumericRecipeIdIs400() throws Exception {
        mvc.perform(get("/api/recipes/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("id must be a number"));
    }

    // --- GET /api/profiles/{id}/recipes ---

    /** Flat JSON: PASS/FAIL plus one readable reason per problem. */
    @Test
    void pantryRecipesAreFlattenedWithVerdictAndReasons() throws Exception {
        RecipeSummary granola = new RecipeSummary(1, "Granola", "https://img/g.jpg", 10,
                List.of("oats"), List.of("honey"), List.of("2 cups oats", "2 tbsp honey"), List.of());
        RecipeSummary rice = new RecipeSummary(2, "Plain Rice", null, 15,
                List.of("rice"), List.of(), List.of("1 cup rice"), List.of());
        Violation honey = new Violation(Restriction.diet(DietType.VEGAN), "2 tbsp honey",
                Violation.Reason.INGREDIENT, "contains an animal product ('honey')");
        when(recipes.searchFromPantry(1L)).thenReturn(new PantryRecipeResult(
                List.of(new RecipeMatch(rice, new SafetyVerdict(SafetyVerdict.Status.PASS, List.of(), List.of())),
                        new RecipeMatch(granola, new SafetyVerdict(SafetyVerdict.Status.FAIL, List.of(honey), List.of()))),
                List.of(new RecipeSearchResult.Skipped("butter", "contains milk ('butter')", "allergic to milk"))));

        mvc.perform(get("/api/profiles/1/recipes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipes[0].id").value(2))
                .andExpect(jsonPath("$.recipes[0].verdict").value("PASS"))
                .andExpect(jsonPath("$.recipes[0].reasons").isEmpty())
                .andExpect(jsonPath("$.recipes[1].title").value("Granola"))
                .andExpect(jsonPath("$.recipes[1].missedIngredients[0]").value("honey"))
                .andExpect(jsonPath("$.recipes[1].verdict").value("FAIL"))
                .andExpect(jsonPath("$.recipes[1].reasons[0]")
                        .value("2 tbsp honey: contains an animal product ('honey') [vegan]"))
                // the raw verdict (with Restriction objects) is not sent
                .andExpect(jsonPath("$.recipes[1].problems").doesNotExist())
                .andExpect(jsonPath("$.skipped[0].ingredient").value("butter"));
    }

    @Test
    void emptyPantryIs200WithNoRecipes() throws Exception {
        when(recipes.searchFromPantry(1L)).thenReturn(new PantryRecipeResult(List.of(), List.of()));

        mvc.perform(get("/api/profiles/1/recipes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipes").isEmpty())
                .andExpect(jsonPath("$.skipped").isEmpty());
    }

    @Test
    void pantryRecipesForUnknownProfileIs404() throws Exception {
        when(recipes.searchFromPantry(9L)).thenThrow(new ProfileNotFoundException(9L));

        mvc.perform(get("/api/profiles/9/recipes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void pantryRecipesWhenSpoonacularIsDownIs502() throws Exception {
        when(recipes.searchFromPantry(1L)).thenThrow(new SpoonacularException("could not reach Spoonacular"));

        mvc.perform(get("/api/profiles/1/recipes"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    void nonNumericPantryProfileIdIs400() throws Exception {
        mvc.perform(get("/api/profiles/abc/recipes"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("id must be a number"));
    }

    @Test
    void unknownRecipeIs404() throws Exception {
        when(recipes.get(1L)).thenThrow(new RecipeNotFoundException(1L));

        mvc.perform(get("/api/recipes/1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("no recipe with id 1"));
    }
}