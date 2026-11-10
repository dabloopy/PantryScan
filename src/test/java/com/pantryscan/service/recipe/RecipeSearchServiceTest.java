package com.pantryscan.service.recipe;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Recipe;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Violation;
import com.pantryscan.repository.PantryItemRepository;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.profile.UserProfileService;
import com.pantryscan.service.safety.SafetyChecker;
import com.pantryscan.service.safety.SafetyVerdict;
import com.pantryscan.service.spoonacular.SpoonacularClient;
import com.pantryscan.service.spoonacular.SpoonacularFilters;
import com.pantryscan.service.spoonacular.SpoonacularMapper;
import com.pantryscan.service.spoonacular.SpoonacularRecipeResponse;
import com.pantryscan.service.spoonacular.SpoonacularSearchResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/*
 Plain unit test: the client, profile service and pantry repo are Mockito
 mocks, so no Spring, no database, no network. SafetyChecker is the REAL one:
 the pantry tests are about its verdicts actually being applied.
 */
class RecipeSearchServiceTest {

    private final SpoonacularClient client = mock(SpoonacularClient.class);
    private final UserProfileService profiles = mock(UserProfileService.class);
    private final PantryItemRepository pantryItems = mock(PantryItemRepository.class);
    private final RecipeSearchService service =
            new RecipeSearchService(client, profiles, pantryItems, new SafetyChecker());

    private static RecipeSummary recipe(long id, List<String> used, List<String> missed) {
        return new RecipeSummary(id, "Recipe " + id, null, 10, used, missed, List.of(), List.of());
    }

    // profile 1, with these restrictions
    private UserProfile profile(Restriction... restrictions) {
        UserProfile p = new UserProfile("Justin");
        for (Restriction r : restrictions) {
            p.add(r);
        }
        when(profiles.get(1L)).thenReturn(p);
        return p;
    }

    @Test
    void ingredientsAreCleanedBeforeSearching() {
        service.search(Arrays.asList(" Eggs", "eggs", "", null, "Jalapeño"), null);

        verify(client).searchByIngredients(List.of("eggs", "jalapeno"), SpoonacularFilters.none());
    }

    @Test
    void noUsableIngredientsIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.search(List.of(" ", ""), null));
        assertThrows(IllegalArgumentException.class, () -> service.search(null, null));
        verify(client, never()).searchByIngredients(anyList(), any());
    }

    @Test
    void withoutProfileNothingIsSkipped() {
        RecipeSearchResult result = service.search(List.of("butter"), null);

        assertTrue(result.skipped().isEmpty());
        verify(client).searchByIngredients(List.of("butter"), SpoonacularFilters.none());
    }

    @Test
    void profileHardRestrictionsBecomeFilters() {
        UserProfile p = profile(Restriction.allergy(Allergen.MILK));

        service.search(List.of("rice"), 1L);

        verify(client).searchByIngredients(List.of("rice"), SpoonacularFilters.from(p));
    }

    @Test
    void unknownProfileIsNotFound() {
        when(profiles.get(9L)).thenThrow(new ProfileNotFoundException(9L));

        assertThrows(ProfileNotFoundException.class, () -> service.search(List.of("rice"), 9L));
        verify(client, never()).searchByIngredients(anyList(), any());
    }

    /*
     Found in manual testing: "egg,butter" with a milk allergy returned no
     recipes at all. Butter is now left out of the search and reported.
     */
    @Test
    void ingredientBreakingAnAllergyIsSkipped() {
        UserProfile p = profile(Restriction.allergy(Allergen.MILK));

        RecipeSearchResult result = service.search(List.of("egg", "butter"), 1L);

        verify(client).searchByIngredients(List.of("egg"), SpoonacularFilters.from(p));
        assertEquals(List.of(new RecipeSearchResult.Skipped("butter", "contains milk ('butter')", "allergic to milk")),
                result.skipped());
    }

    @Test
    void ingredientBreakingADietIsSkipped() {
        profile(Restriction.diet(DietType.VEGAN));

        RecipeSearchResult result = service.search(List.of("rice", "chicken"), 1L);

        assertEquals(1, result.skipped().size());
        assertEquals("chicken", result.skipped().get(0).ingredient());
        assertEquals("vegan", result.skipped().get(0).rule());
    }

    /** Nothing safe left to search with: no Spoonacular call, no quota spent. */
    @Test
    void allIngredientsSkippedMeansNoSearch() {
        profile(Restriction.allergy(Allergen.MILK));

        RecipeSearchResult result = service.search(List.of("butter", "cheese"), 1L);

        assertTrue(result.recipes().isEmpty());
        assertEquals(2, result.skipped().size());
        verify(client, never()).searchByIngredients(anyList(), any());
    }

    /** Dislikes are soft: never skipped from the search. */
    @Test
    void dislikedIngredientIsNotSkipped() {
        profile(Restriction.dislike("rice"));

        RecipeSearchResult result = service.search(List.of("rice"), 1L);

        assertTrue(result.skipped().isEmpty());
    }

    /*
     Dislikes keep the recipe but rank it last, and say which dislike it has.
     Recipes without dislikes keep Spoonacular's order (fewest missing first).
     */
    @Test
    void dislikedRecipesAreMarkedAndRankedLast() {
        profile(Restriction.dislike("Cilantro"));
        when(client.searchByIngredients(anyList(), any())).thenReturn(List.of(
                recipe(1, List.of("rice"), List.of("fresh cilantro")),   // disliked (missed list)
                recipe(2, List.of("rice", "egg"), List.of()),
                recipe(3, List.of("rice"), List.of("lime"))));

        List<RecipeSummary> out = service.search(List.of("rice"), 1L).recipes();

        assertEquals(List.of(2L, 3L, 1L), out.stream().map(RecipeSummary::id).toList());
        assertEquals(List.of("cilantro"), out.get(2).dislikedIngredients());
        assertTrue(out.get(0).dislikedIngredients().isEmpty());
    }

    /*
     Real Spoonacular data: the plain name drops "bread crumbs", so the
     dislike is only visible in the recipe line.
     */
    @Test
    void dislikeFoundInRecipeLineWhenNameMissesIt() {
        profile(Restriction.dislike("bread crumbs"));
        when(client.searchByIngredients(anyList(), any())).thenReturn(List.of(
                new RecipeSummary(659581, "Scotch Eggs", null, 45,
                        List.of("eggs"), List.of("bulk sausage", "corn meal"),
                        List.of("9 eggs", "1 pound bulk sausage", "1 cup bread crumbs or corn meal"),
                        List.of())));

        List<RecipeSummary> out = service.search(List.of("eggs"), 1L).recipes();

        assertEquals(List.of("bread crumbs"), out.get(0).dislikedIngredients());
    }

    @Test
    void getReturnsRecipeOrNotFound() {
        when(client.getRecipe(5L)).thenReturn(Optional.empty());

        assertThrows(RecipeNotFoundException.class, () -> service.get(5L));
    }

    // =====================================================================
    // searchFromPantry
    // =====================================================================

    /** The tags may say vegan; our check reads the recipe lines. */
    @Test
    void veganProfileAndRecipeListingHoneyFails() {
        profile(Restriction.diet(DietType.VEGAN));
        pantry(handEntered("Oats"));
        searchReturns(recipe(1, List.of("oats"), List.of("honey")));
        detailsReturn(details(1, "Granola", "2 cups oats", "2 tbsp honey"));

        RecipeMatch m = service.searchFromPantry(1L).recipes().get(0);

        assertEquals(SafetyVerdict.Status.FAIL, m.verdict().status());
        assertEquals("contains an animal product ('honey')", m.verdict().problems().get(0).detail());
    }

    /*
     "chocolate spread" says nothing about milk; the Nutella label in the
     pantry does. NOTE: the pantry item is linked to the recipe line by name
     (SafetyChecker.sameFood), so the item's name has to contain the line.
     A pantry item named just "Nutella" would NOT match "chocolate spread".
     */
    @Test
    void milkAllergyFailsViaPantryLabelNotRecipeText() {
        UserProfile p = profile(Restriction.allergy(Allergen.MILK));
        PantryItem nutella = PantryItem.builder("Nutella Hazelnut Chocolate Spread")
                .ingredients("Sugar", "Palm oil", "Hazelnuts", "Cocoa")
                .allergens(Allergen.MILK)
                .quantity(400, "g").build();
        pantry(nutella);
        searchReturns(recipe(1, List.of("chocolate spread"), List.of("bread")));
        detailsReturn(details(1, "Chocolate Toast", "2 slices bread", "chocolate spread"));

        SafetyVerdict v = service.searchFromPantry(1L).recipes().get(0).verdict();

        assertEquals(SafetyVerdict.Status.FAIL, v.status());
        assertEquals(1, v.problems().size());
        assertEquals("Nutella Hazelnut Chocolate Spread", v.problems().get(0).food());
        assertEquals(Violation.Reason.DECLARED, v.problems().get(0).reason());
        // and the recipe text on its own really is clean
        assertTrue(new SafetyChecker().check(
                new Recipe("Chocolate Toast", List.of("2 slices bread", "chocolate spread"), List.of(), Set.of()),
                p).passed());
    }

    /** All PASS: fewest missing first, ties broken by title. */
    @Test
    void allPassSortedByMissingThenTitle() {
        profile(Restriction.allergy(Allergen.MILK));
        pantry(handEntered("Rice"));
        searchReturns(
                titled(1, "Zucchini Rice", List.of("a", "b")),
                titled(2, "Plain Rice", List.of()),
                titled(3, "Bean Rice", List.of("a")),
                titled(4, "Apple Rice", List.of("a")));
        detailsReturn(details(1, "Zucchini Rice", "rice"), details(2, "Plain Rice", "rice"),
                details(3, "Bean Rice", "rice"), details(4, "Apple Rice", "rice"));

        PantryRecipeResult result = service.searchFromPantry(1L);

        assertEquals(List.of(2L, 4L, 3L, 1L), ids(result));
        assertEquals(4, result.passing().size());
    }

    /** A safe recipe that needs more shopping still ranks above an unsafe one. */
    @Test
    void failIsKeptButRankedAfterEveryPass() {
        profile(Restriction.allergy(Allergen.MILK));
        pantry(handEntered("Rice"));
        searchReturns(
                titled(1, "Cheesy Rice", List.of()),
                titled(2, "Rice Bowl", List.of("a", "b", "c")));
        detailsReturn(details(1, "Cheesy Rice", "1 cup rice", "1 cup milk"),
                details(2, "Rice Bowl", "1 cup rice"));

        PantryRecipeResult result = service.searchFromPantry(1L);

        assertEquals(List.of(2L, 1L), ids(result));
        assertFalse(result.recipes().get(1).passed());
        assertEquals(List.of(2L), result.passing().stream().map(m -> m.recipe().id()).toList());
    }

    /** No pantry: empty result (the endpoint answers 200), no quota spent. */
    @Test
    void emptyPantryIsEmptyResultNotAnError() {
        profile(Restriction.allergy(Allergen.MILK));   // pantry repo unstubbed -> empty list

        PantryRecipeResult result = service.searchFromPantry(1L);

        assertTrue(result.recipes().isEmpty());
        assertTrue(result.skipped().isEmpty());
        verify(client, never()).searchByIngredients(anyList(), any());
        verify(client, never()).getRecipes(anyList());
    }

    @Test
    void pantryOfUnknownProfileIsNotFound() {
        when(profiles.get(9L)).thenThrow(new ProfileNotFoundException(9L));

        assertThrows(ProfileNotFoundException.class, () -> service.searchFromPantry(9L));
        verify(client, never()).searchByIngredients(anyList(), any());
    }

    /** Pantry items that break a rule are skipped from the search, and reported. */
    @Test
    void conflictingPantryItemIsSkippedAndReported() {
        UserProfile p = profile(Restriction.allergy(Allergen.MILK));
        pantry(handEntered("Rice"), handEntered("Butter"));

        PantryRecipeResult result = service.searchFromPantry(1L);

        verify(client).searchByIngredients(List.of("rice"), SpoonacularFilters.from(p));
        assertEquals("butter", result.skipped().get(0).ingredient());
    }

    /** Details missing: we couldn't check it, so it must not look safe. */
    @Test
    void recipeWithoutDetailsFailsWithNoInfo() {
        profile(Restriction.allergy(Allergen.MILK));
        pantry(handEntered("Rice"));
        searchReturns(recipe(1, List.of("rice"), List.of()));
        // getRecipes unstubbed -> empty map

        SafetyVerdict v = service.searchFromPantry(1L).recipes().get(0).verdict();

        assertEquals(SafetyVerdict.Status.FAIL, v.status());
        assertEquals(Violation.Reason.NO_INFO, v.problems().get(0).reason());
    }

    /** No allergies or diets: nothing to check, so no details call. */
    @Test
    void noHardRestrictionsSkipsTheDetailsCall() {
        profile(Restriction.dislike("cilantro"));
        pantry(handEntered("Rice"));
        searchReturns(recipe(1, List.of("rice"), List.of()));

        PantryRecipeResult result = service.searchFromPantry(1L);

        assertTrue(result.recipes().get(0).passed());
        verify(client, never()).getRecipes(anyList());
    }

    /*
     Success case on recorded Spoonacular data (src/test/resources/spoonacular):
     a milk allergy and a pantry of eggs and rice. Both recipes are dairy-free,
     so both PASS, fewest missing first.
     */
    @Test
    void recordedDataSuccessCase() throws IOException {
        UserProfile p = profile(Restriction.allergy(Allergen.MILK));
        pantry(handEntered("Eggs"), handEntered("Rice"));
        when(client.searchByIngredients(anyList(), any())).thenReturn(recordedSearch());
        when(client.getRecipes(anyList())).thenReturn(recordedDetails());

        PantryRecipeResult result = service.searchFromPantry(1L);

        verify(client).searchByIngredients(List.of("eggs", "rice"), SpoonacularFilters.from(p));
        verify(client).getRecipes(List.of(716429L, 642583L));
        assertEquals(List.of(716429L, 642583L), ids(result));
        assertTrue(result.recipes().stream().allMatch(RecipeMatch::passed));
        assertEquals(2, result.passing().size());
        assertEquals("Fried Rice with Egg", result.recipes().get(0).recipe().title());
    }

    /** Same recorded data, vegetarian: the soup's chicken broth fails it. */
    @Test
    void recordedDataVegetarianFailsChickenBroth() throws IOException {
        profile(Restriction.diet(DietType.VEGETARIAN));
        pantry(handEntered("Eggs"), handEntered("Rice"));
        when(client.searchByIngredients(anyList(), any())).thenReturn(recordedSearch());
        when(client.getRecipes(anyList())).thenReturn(recordedDetails());

        PantryRecipeResult result = service.searchFromPantry(1L);

        assertEquals(List.of(716429L, 642583L), ids(result));
        RecipeMatch soup = result.recipes().get(1);
        assertFalse(soup.passed());
        assertTrue(soup.verdict().problems().get(0).detail().contains("chicken"),
                soup.verdict().summary());
        assertEquals(List.of(716429L), result.passing().stream().map(m -> m.recipe().id()).toList());
    }

    // --- pantry helpers ---

    // a hand-entered item: no ingredients typed, so the name is the ingredient
    private static PantryItem handEntered(String name) {
        return PantryItem.builder(name).ingredients(name).quantity(1, "count").build();
    }

    private void pantry(PantryItem... items) {
        when(pantryItems.findByUser(1L)).thenReturn(List.of(items));
    }

    private void searchReturns(RecipeSummary... recipes) {
        when(client.searchByIngredients(anyList(), any())).thenReturn(List.of(recipes));
    }

    private void detailsReturn(RecipeDetails... details) {
        Map<Long, RecipeDetails> map = new LinkedHashMap<>();
        for (RecipeDetails d : details) {
            map.put(d.id(), d);
        }
        when(client.getRecipes(anyList())).thenReturn(map);
    }

    private static RecipeSummary titled(long id, String title, List<String> missed) {
        return new RecipeSummary(id, title, null, 10, List.of("rice"), missed, List.of(), List.of());
    }

    private static RecipeDetails details(long id, String title, String... lines) {
        return new RecipeDetails(id, title, null, 10, 2, null, List.of(lines), List.of("Cook it."));
    }

    private static List<Long> ids(PantryRecipeResult result) {
        return result.recipes().stream().map(m -> m.recipe().id()).toList();
    }

    // --- recorded Spoonacular data, through the real mapper ---

    private static final ObjectMapper JSON = new ObjectMapper();

    private List<RecipeSummary> recordedSearch() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/spoonacular/complex-search.json")) {
            return SpoonacularMapper.toSummaries(JSON.readValue(in, SpoonacularSearchResponse.class));
        }
    }

    private Map<Long, RecipeDetails> recordedDetails() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/spoonacular/recipe-information-bulk.json")) {
            Map<Long, RecipeDetails> map = new LinkedHashMap<>();
            for (SpoonacularRecipeResponse r : JSON.readValue(in, SpoonacularRecipeResponse[].class)) {
                map.put(r.id(), SpoonacularMapper.toDetails(r));
            }
            return map;
        }
    }
}
