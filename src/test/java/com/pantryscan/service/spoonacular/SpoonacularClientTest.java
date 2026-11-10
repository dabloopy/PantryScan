package com.pantryscan.service.spoonacular;

import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/*
 Same setup as OpenFoodFactsClientTest: @RestClientTest loads only the
 client and wires a MockRestServiceServer into its RestClient, so no request
 ever leaves the machine and no real API key is needed.
 */
@RestClientTest(value = SpoonacularClient.class, properties = "spoonacular.api-key=test-key")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class SpoonacularClientTest {

    private static final String BASE = "https://api.spoonacular.com";
    private static final String SEARCH = BASE + "/recipes/complexSearch?";
    private static final String RECIPE_716429 = BASE + "/recipes/716429/information?includeNutrition=false";

    @Autowired
    private SpoonacularClient client;

    @Autowired
    private MockRestServiceServer server;

    /** "We can search by ingredients, with the profile's filters and our key." */
    @Test
    void searchSendsIngredientsFiltersAndKey() throws IOException {
        server.expect(requestTo(startsWith(SEARCH)))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(queryParam("includeIngredients", "egg,rice"))
                .andExpect(queryParam("fillIngredients", "true"))
                .andExpect(queryParam("addRecipeInformation", "true"))
                .andExpect(queryParam("sort", "min-missing-ingredients"))
                .andExpect(queryParam("number", String.valueOf(SpoonacularClient.RESULTS)))
                .andExpect(queryParam("intolerances", "dairy,peanut"))
                .andExpect(queryParam("diet", "vegan"))
                .andExpect(queryParam("excludeIngredients", "mustard"))
                .andRespond(withSuccess(fixture("/spoonacular/complex-search.json"), MediaType.APPLICATION_JSON));

        client.searchByIngredients(List.of("egg", "rice"),
                new SpoonacularFilters(List.of("dairy", "peanut"), List.of("vegan"), List.of("mustard")));

        server.verify();
    }

    /** No profile → no filter parameters at all (not empty ones). */
    @Test
    void searchWithoutFiltersLeavesThemOff() throws IOException {
        server.expect(requestTo(startsWith(SEARCH)))
                .andExpect(requestTo(not(containsString("intolerances"))))
                .andExpect(requestTo(not(containsString("diet"))))
                .andExpect(requestTo(not(containsString("excludeIngredients"))))
                .andRespond(withSuccess(fixture("/spoonacular/complex-search.json"), MediaType.APPLICATION_JSON));

        client.searchByIngredients(List.of("egg"), SpoonacularFilters.none());

        server.verify();
    }

    /** The JSON comes back as our RecipeSummary, in Spoonacular's order. */
    @Test
    void searchParsesResults() throws IOException {
        server.expect(requestTo(startsWith(SEARCH)))
                .andRespond(withSuccess(fixture("/spoonacular/complex-search.json"), MediaType.APPLICATION_JSON));

        List<RecipeSummary> results = client.searchByIngredients(List.of("egg", "rice"), SpoonacularFilters.none());

        assertEquals(2, results.size());
        RecipeSummary first = results.get(0);
        assertEquals(716429, first.id());
        assertEquals("Fried Rice with Egg", first.title());
        assertEquals(20, first.readyInMinutes());
        assertEquals(List.of("egg", "rice"), first.usedIngredients());
        assertEquals(List.of("green onions"), first.missedIngredients());
        assertEquals(List.of("2 eggs", "2 cups cooked rice", "2 green onions, sliced"), first.ingredientLines());
        assertTrue(first.dislikedIngredients().isEmpty());
    }

    @Test
    void getRecipeParsesDetails() throws IOException {
        server.expect(requestTo(RECIPE_716429))
                .andExpect(header("x-api-key", "test-key"))
                .andRespond(withSuccess(fixture("/spoonacular/recipe-information.json"), MediaType.APPLICATION_JSON));

        Optional<RecipeDetails> recipe = client.getRecipe(716429);

        assertTrue(recipe.isPresent());
        assertEquals("Fried Rice with Egg", recipe.get().title());
        assertEquals(2, recipe.get().servings());
        assertEquals("2 cups cooked rice", recipe.get().ingredients().get(1));
        assertEquals(3, recipe.get().steps().size());
        assertEquals("Scramble the eggs in a hot pan and set aside.", recipe.get().steps().get(0));
        server.verify();
    }

    /** Unknown recipe id → empty, no exception. */
    @Test
    void getRecipeReturnsEmptyWhenNotFound() {
        server.expect(requestTo(BASE + "/recipes/1/information?includeNutrition=false"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertTrue(client.getRecipe(1).isEmpty());
        server.verify();
    }

    /** Several recipes, one request (informationBulk), keyed by id. */
    @Test
    void getRecipesFetchesAllIdsInOneRequest() throws IOException {
        server.expect(requestTo(startsWith(BASE + "/recipes/informationBulk?")))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(queryParam("ids", "716429,642583"))
                .andExpect(queryParam("includeNutrition", "false"))
                .andRespond(withSuccess(fixture("/spoonacular/recipe-information-bulk.json"), MediaType.APPLICATION_JSON));

        Map<Long, RecipeDetails> recipes = client.getRecipes(List.of(716429L, 642583L));

        assertEquals(List.of(716429L, 642583L), List.copyOf(recipes.keySet()));
        assertEquals("Fried Rice with Egg", recipes.get(716429L).title());
        assertEquals("4 cups chicken broth", recipes.get(642583L).ingredients().get(1));
        assertEquals(2, recipes.get(642583L).steps().size());
        server.verify();
    }

    /** No ids → no request, no quota spent. */
    @Test
    void getRecipesWithNoIdsMakesNoRequest() {
        assertTrue(client.getRecipes(List.of()).isEmpty());
        server.verify();   // no expectations set, so this fails if any request was made
    }

    @Test
    void getRecipesServerErrorThrowsSpoonacularException() {
        server.expect(requestTo(startsWith(BASE + "/recipes/informationBulk?"))).andRespond(withServerError());

        assertThrows(SpoonacularException.class, () -> client.getRecipes(List.of(1L)));
    }

    @Test
    void badKeyThrowsSpoonacularException() {
        server.expect(requestTo(startsWith(SEARCH))).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        SpoonacularException e = assertThrows(SpoonacularException.class,
                () -> client.searchByIngredients(List.of("egg"), SpoonacularFilters.none()));
        assertTrue(e.getMessage().contains("API key"));
    }

    /** Spoonacular answers 402 when the daily quota is used up. */
    @Test
    void quotaUsedUpThrowsSpoonacularException() {
        server.expect(requestTo(startsWith(SEARCH))).andRespond(withStatus(HttpStatus.PAYMENT_REQUIRED));

        SpoonacularException e = assertThrows(SpoonacularException.class,
                () -> client.searchByIngredients(List.of("egg"), SpoonacularFilters.none()));
        assertTrue(e.getMessage().contains("quota"));
    }

    @Test
    void serverErrorThrowsSpoonacularException() {
        server.expect(requestTo(RECIPE_716429)).andRespond(withServerError());

        assertThrows(SpoonacularException.class, () -> client.getRecipe(716429));
    }

    /** No key → fail fast with a clear message, without calling Spoonacular. */
    @Test
    void missingKeyThrowsWithoutCallingSpoonacular() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer noCalls = MockRestServiceServer.bindTo(builder).build();
        SpoonacularClient noKey = new SpoonacularClient(builder, BASE, " ");

        SpoonacularException e = assertThrows(SpoonacularException.class,
                () -> noKey.searchByIngredients(List.of("egg"), SpoonacularFilters.none()));
        assertTrue(e.getMessage().contains("SPOONACULAR_API_KEY"));
        noCalls.verify();   // no expectations set, so this fails if any request was made
    }

    private String fixture(String path) throws IOException {
        return new String(getClass().getResourceAsStream(path).readAllBytes(), StandardCharsets.UTF_8);
    }
}