package com.pantryscan.web.api;

import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.recipe.RecipeNotFoundException;
import com.pantryscan.service.recipe.RecipeSearchResult;
import com.pantryscan.service.recipe.RecipeSearchService;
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

    @Test
    void unknownRecipeIs404() throws Exception {
        when(recipes.get(1L)).thenThrow(new RecipeNotFoundException(1L));

        mvc.perform(get("/api/recipes/1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("no recipe with id 1"));
    }
}