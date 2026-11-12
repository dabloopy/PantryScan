package com.pantryscan.service.spoonacular;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/*
 Plain unit test: no Spring context, no network, no key. Points the client
 at src/test/resources/spoonacular-fixtures-test (small hand-written files),
 so these tests don't depend on whatever the real demo capture contains.
 */
class FixtureSpoonacularClientTest {

    private static final String TEST_DIR = "spoonacular-fixtures-test";

    private FixtureSpoonacularClient client(String dir) {
        return new FixtureSpoonacularClient(new ObjectMapper(), dir);
    }

    /** "Search works with no key and returns the recorded recipes." */
    @Test
    void searchServesTheRecordedResults() {
        List<RecipeSummary> out = client(TEST_DIR).searchByIngredients(
                List.of("Nutella"), SpoonacularFilters.none());

        assertEquals(List.of(1001L, 1002L), out.stream().map(RecipeSummary::id).toList());
        RecipeSummary first = out.get(0);
        assertEquals("Nutella Rice Pudding", first.title());
        assertEquals(List.of("jasmine rice", "nutella"), first.usedIngredients());
        assertEquals(List.of("sugar"), first.missedIngredients());
    }

    /** The query is ignored on purpose: any search gets the demo results. */
    @Test
    void searchIgnoresTheQuery() {
        FixtureSpoonacularClient c = client(TEST_DIR);
        assertEquals(c.searchByIngredients(List.of("Nutella"), SpoonacularFilters.none()),
                c.searchByIngredients(List.of("tofu", "kale"), SpoonacularFilters.none()));
    }

    @Test
    void recipeDetailsComeFromTheirFile() {
        Optional<RecipeDetails> r = client(TEST_DIR).getRecipe(1001);

        assertTrue(r.isPresent());
        assertEquals(4, r.get().servings());
        assertEquals(List.of("1 cup jasmine rice", "2 tbsp Nutella", "1/4 cup sugar"), r.get().ingredients());
        assertEquals(List.of("Cook the rice.", "Stir in the Nutella and sugar."), r.get().steps());
    }

    /** No file for an id behaves like a live 404: empty, not an error. */
    @Test
    void unknownRecipeIsEmpty() {
        assertTrue(client(TEST_DIR).getRecipe(999).isEmpty());
    }

    /** Bulk lookup skips ids with no file, like informationBulk does. */
    @Test
    void bulkReturnsOnlyKnownIds() {
        Map<Long, RecipeDetails> out = client(TEST_DIR).getRecipes(List.of(1001L, 1002L, 999L));

        // 1002 is in the search but has no details file in the test fixtures
        assertEquals(List.of(1001L), List.copyOf(out.keySet()));
    }

    @Test
    void bulkWithNoIdsIsEmpty() {
        assertTrue(client(TEST_DIR).getRecipes(List.of()).isEmpty());
    }

    /** Missing fixtures stop the app at startup, with a message saying how to fix it. */
    @Test
    void missingFixturesFailAtStartup() {
        SpoonacularException e = assertThrows(SpoonacularException.class, () -> client("no-such-dir"));
        assertTrue(e.getMessage().contains("capture-fixtures.sh"));
    }
}
