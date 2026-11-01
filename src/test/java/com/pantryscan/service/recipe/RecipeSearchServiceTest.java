package com.pantryscan.service.recipe;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.profile.UserProfileService;
import com.pantryscan.service.spoonacular.SpoonacularClient;
import com.pantryscan.service.spoonacular.SpoonacularFilters;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/*
 Plain unit test: the client and profile service are Mockito mocks, so no
 Spring, no database, no network.
 */
class RecipeSearchServiceTest {

    private final SpoonacularClient client = mock(SpoonacularClient.class);
    private final UserProfileService profiles = mock(UserProfileService.class);
    private final RecipeSearchService service = new RecipeSearchService(client, profiles);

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
}
