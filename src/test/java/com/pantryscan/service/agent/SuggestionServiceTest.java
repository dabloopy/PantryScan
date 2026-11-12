package com.pantryscan.service.agent;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Violation;
import com.pantryscan.service.pantry.PantryEntry;
import com.pantryscan.service.pantry.PantryService;
import com.pantryscan.service.pantry.PantryView;
import com.pantryscan.service.recipe.PantryRecipeResult;
import com.pantryscan.service.recipe.RecipeMatch;
import com.pantryscan.service.recipe.RecipeSearchService;
import com.pantryscan.service.safety.SafetyVerdict;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SuggestionService only sequences other services, so every collaborator is
 * a mock and the tests check one thing: what it passes along. The important
 * property is that FAIL recipes never reach the agent.
 */
class SuggestionServiceTest {

    private final PantryService pantry = mock(PantryService.class);
    private final RecipeSearchService recipes = mock(RecipeSearchService.class);
    private final RecipeAgent agent = mock(RecipeAgent.class);
    private final SuggestionService service = new SuggestionService(pantry, recipes, agent);

    private static final UserProfile PROFILE = new UserProfile("Demo");

    private static final PantryItem EGGS = new PantryItem("Eggs", null, List.of("Eggs"),
            Set.of(Allergen.EGGS), NutritionFacts.empty(), 12, "count");

    private static RecipeSummary recipe(long id, String title) {
        return new RecipeSummary(id, title, null, 10, List.of("eggs"), List.of(), List.of(), List.of());
    }

    private static SafetyVerdict pass() {
        return new SafetyVerdict(SafetyVerdict.Status.PASS, List.of(), List.of());
    }

    // SafetyVerdict insists a FAIL carries at least one problem.
    private static SafetyVerdict fail() {
        Violation honey = new Violation(Restriction.diet(DietType.VEGAN), "2 tbsp honey",
                Violation.Reason.INGREDIENT, "contains an animal product ('honey')");
        return new SafetyVerdict(SafetyVerdict.Status.FAIL, List.of(honey), List.of());
    }

    // rating may be null: PantryEntry documents that as "no nutrition data"
    private static PantryView view() {
        return new PantryView(PROFILE, List.of(new PantryEntry(EGGS, pass(), null)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void onlyPassingRecipesReachTheAgent() {
        RecipeSummary omelette = recipe(1, "Omelette");
        RecipeSummary honeyCake = recipe(2, "Honey cake");
        when(pantry.view(7L)).thenReturn(view());
        when(recipes.searchFromPantry(7L)).thenReturn(new PantryRecipeResult(
                List.of(new RecipeMatch(omelette, pass()), new RecipeMatch(honeyCake, fail())),
                List.of()));
        when(agent.suggest(any(), anyList(), anyList()))
                .thenReturn(new AgentSuggestions(List.of(), List.of()));

        service.suggest(7L);

        ArgumentCaptor<List<RecipeSummary>> candidates = ArgumentCaptor.forClass(List.class);
        verify(agent).suggest(eq(PROFILE), eq(List.of(EGGS)), candidates.capture());
        assertEquals(List.of(omelette), candidates.getValue());   // honeyCake (FAIL) never left this class
    }

    @Test
    void passesTheAgentsAnswerThroughUnchanged() {
        when(pantry.view(7L)).thenReturn(view());
        when(recipes.searchFromPantry(7L)).thenReturn(new PantryRecipeResult(
                List.of(new RecipeMatch(recipe(1, "Omelette"), pass())), List.of()));
        AgentSuggestions answer = new AgentSuggestions(
                List.of(new AgentSuggestions.Suggestion(1, "Omelette", "Quick.", List.of())),
                List.of());
        when(agent.suggest(any(), anyList(), anyList())).thenReturn(answer);

        assertEquals(answer, service.suggest(7L));
    }

    @Test
    void noPassingRecipesStillAsksAgentWithEmptyList() {
        // RecipeAgent itself short-circuits an empty list without a model call;
        // this class doesn't duplicate that decision.
        when(pantry.view(7L)).thenReturn(view());
        when(recipes.searchFromPantry(7L)).thenReturn(new PantryRecipeResult(
                List.of(new RecipeMatch(recipe(2, "Honey cake"), fail())), List.of()));
        when(agent.suggest(any(), anyList(), anyList()))
                .thenReturn(new AgentSuggestions(List.of(), List.of()));

        AgentSuggestions out = service.suggest(7L);

        verify(agent).suggest(eq(PROFILE), eq(List.of(EGGS)), eq(List.of()));
        assertTrue(out.suggestions().isEmpty());
    }

    @Test
    void unknownProfileFailsBeforeAnySearch() {
        when(pantry.view(42L)).thenThrow(new com.pantryscan.service.profile.ProfileNotFoundException(42L));

        org.junit.jupiter.api.Assertions.assertThrows(
                com.pantryscan.service.profile.ProfileNotFoundException.class, () -> service.suggest(42L));
        verify(recipes, never()).searchFromPantry(42L);
        verify(agent, never()).suggest(any(), anyList(), anyList());
    }
}