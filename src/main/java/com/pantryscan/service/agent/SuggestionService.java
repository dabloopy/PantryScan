package com.pantryscan.service.agent;

import com.pantryscan.model.PantryItem;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.service.pantry.PantryEntry;
import com.pantryscan.service.pantry.PantryService;
import com.pantryscan.service.pantry.PantryView;
import com.pantryscan.service.recipe.PantryRecipeResult;
import com.pantryscan.service.recipe.RecipeMatch;
import com.pantryscan.service.recipe.RecipeSearchService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**

 * 
 * SuggestionService is the glue that connects all the other services together, and is the entry point for the API.
 * 
 * Profile -> Pantry -> Spoonacular -> SafetyChecker -> Agent -> Suggestions
 * 
 * agent.suggest() is the last step in the sequence. It takes a profile, pantry items, and candidate recipes,
 * and returns a ranked list of suggestions, with explanations and substitutions.
 * 
 */
@Service
public class SuggestionService {

    private final PantryService pantry;
    private final RecipeSearchService recipes;
    private final RecipeAgent agent;

    public SuggestionService(PantryService pantry, RecipeSearchService recipes, RecipeAgent agent) {
        this.pantry = pantry;
        this.recipes = recipes;
        this.agent = agent;
    }

    /**
     * @throws com.pantryscan.service.profile.ProfileNotFoundException unknown profile (404)
     * @throws com.pantryscan.service.spoonacular.SpoonacularException recipes unavailable (502)
     * @throws AgentException model unavailable or malformed (502)
     */
    public AgentSuggestions suggest(long profileId) {
        PantryView view = pantry.view(profileId);          // 404 here if the profile doesn't exist
        PantryRecipeResult found = recipes.searchFromPantry(profileId);

        List<RecipeSummary> safe = new ArrayList<>();
        for (RecipeMatch match : found.passing()) {         // PASS only — the contract RecipeAgent relies on
            safe.add(match.recipe());
        }
        List<PantryItem> items = new ArrayList<>();
        for (PantryEntry entry : view.entries()) {
            items.add(entry.item());
        }
        return agent.suggest(view.profile(), items, safe);
    }
}