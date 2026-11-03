package com.pantryscan.service.spoonacular;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/*
 Mapper edge cases. Inputs are small JSON strings parsed the same way the
 client parses them, so these also prove the records accept partial JSON.
 */
class SpoonacularMapperTest {

    private final ObjectMapper json = new ObjectMapper();

    private SpoonacularSearchResponse search(String body) throws Exception {
        return json.readValue(body, SpoonacularSearchResponse.class);
    }

    private SpoonacularRecipeResponse recipe(String body) throws Exception {
        return json.readValue(body, SpoonacularRecipeResponse.class);
    }

    @Test
    void summaryUsesPlainIngredientNames() throws Exception {
        List<RecipeSummary> out = SpoonacularMapper.toSummaries(search("""
                {"results": [{"id": 1, "title": " Omelette ", "readyInMinutes": 10,
                  "usedIngredients": [{"name": "egg", "original": "3 large eggs"}],
                  "missedIngredients": [{"name": "chives", "original": "1 tbsp chives"}]}]}
                """));

        RecipeSummary r = out.get(0);
        assertEquals("Omelette", r.title());
        assertEquals(List.of("egg"), r.usedIngredients());
        assertEquals(List.of("chives"), r.missedIngredients());
    }

    /** Lines: used then missed, as written; the name stands in when there's no original. */
    @Test
    void summaryKeepsRecipeLines() throws Exception {
        List<RecipeSummary> out = SpoonacularMapper.toSummaries(search("""
                {"results": [{"id": 659581, "title": "Scotch Eggs",
                  "usedIngredients": [{"name": "eggs", "original": "9 eggs"}],
                  "missedIngredients": [{"name": "corn meal", "original": "1 cup bread crumbs or corn meal"},
                                        {"name": "salt"}]}]}
                """));

        RecipeSummary r = out.get(0);
        assertEquals(List.of("eggs"), r.usedIngredients());
        assertEquals(List.of("corn meal", "salt"), r.missedIngredients());
        assertEquals(List.of("9 eggs", "1 cup bread crumbs or corn meal", "salt"), r.ingredientLines());
    }

    /** Missing fields must not crash the mapper. */
    @Test
    void summaryToleratesMissingFields() throws Exception {
        List<RecipeSummary> out = SpoonacularMapper.toSummaries(search("""
                {"results": [{"id": 2, "title": "",
                  "usedIngredients": [{"original": "no name"}, {"name": "  "}, {"name": "salt"}]}]}
                """));

        RecipeSummary r = out.get(0);
        assertEquals("Untitled recipe", r.title());
        assertNull(r.image());
        assertNull(r.readyInMinutes());
        assertEquals(List.of("salt"), r.usedIngredients());
        assertTrue(r.missedIngredients().isEmpty());
    }

    @Test
    void noResultsGivesEmptyList() throws Exception {
        assertTrue(SpoonacularMapper.toSummaries(search("{}")).isEmpty());
        assertTrue(SpoonacularMapper.toSummaries(null).isEmpty());
    }

    /** Steps from every section, in order; recipe lines as written. */
    @Test
    void detailsFlattenSectionsAndPreferOriginalLines() throws Exception {
        RecipeDetails d = SpoonacularMapper.toDetails(recipe("""
                {"id": 3, "title": "Cake",
                 "extendedIngredients": [{"name": "flour", "original": "2 cups flour"},
                                         {"name": "sugar"}],
                 "analyzedInstructions": [
                   {"name": "", "steps": [{"number": 1, "step": "Mix."}]},
                   {"name": "Frosting", "steps": [{"number": 1, "step": "Whip."}, {"number": 2, "step": " "}]}
                 ]}
                """));

        assertEquals(List.of("2 cups flour", "sugar"), d.ingredients());
        assertEquals(List.of("Mix.", "Whip."), d.steps());
    }

    @Test
    void detailsWithNoInstructionsHasNoSteps() throws Exception {
        RecipeDetails d = SpoonacularMapper.toDetails(recipe("{\"id\": 4, \"title\": \"Toast\"}"));

        assertTrue(d.steps().isEmpty());
        assertTrue(d.ingredients().isEmpty());
    }
}