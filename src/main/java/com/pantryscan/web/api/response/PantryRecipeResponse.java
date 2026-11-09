package com.pantryscan.web.api.response;

import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Violation;
import com.pantryscan.service.recipe.PantryRecipeResult;
import com.pantryscan.service.recipe.RecipeMatch;
import com.pantryscan.service.recipe.RecipeSearchResult;

import java.util.ArrayList;
import java.util.List;

/**
 * JSON for GET /api/profiles/{id}/recipes, flattened for the page.
 * <p>
 * Built from a PantryRecipeResult, never sent as the domain object itself:
 * the service keeps the full SafetyVerdict (the agent needs it), the page
 * only needs PASS/FAIL and one readable line per problem.
 * <p>
 * {"recipes": [{"id": 716429, ..., "verdict": "FAIL",
 *   "reasons": ["honey: contains an animal product ('honey') [vegan]"]}],
 *  "skipped": [{"ingredient": "butter", "reason": "...", "rule": "allergic to milk"}]}
 */
public record PantryRecipeResponse(List<Match> recipes, List<RecipeSearchResult.Skipped> skipped) {

    /**
     * @param verdict "PASS" or "FAIL"
     * @param reasons Violation.message() for each problem; empty on PASS
     */
    public record Match(long id, String title, String image, Integer readyInMinutes,
                        List<String> usedIngredients, List<String> missedIngredients,
                        List<String> dislikedIngredients, String verdict, List<String> reasons) {

        static Match from(RecipeMatch m) {
            RecipeSummary r = m.recipe();
            List<String> reasons = new ArrayList<>();
            for (Violation v : m.verdict().problems()) {
                reasons.add(v.message());
            }
            return new Match(r.id(), r.title(), r.image(), r.readyInMinutes(),
                    r.usedIngredients(), r.missedIngredients(), r.dislikedIngredients(),
                    m.verdict().status().name(), reasons);
        }
    }

    public static PantryRecipeResponse from(PantryRecipeResult result) {
        List<Match> recipes = new ArrayList<>();
        for (RecipeMatch m : result.recipes()) {
            recipes.add(Match.from(m));
        }
        return new PantryRecipeResponse(recipes, result.skipped());
    }
}
