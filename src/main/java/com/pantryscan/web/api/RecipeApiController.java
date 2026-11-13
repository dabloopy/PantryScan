package com.pantryscan.web.api;

import com.pantryscan.model.RecipeDetails;
import com.pantryscan.service.recipe.RecipeSearchResult;
import com.pantryscan.service.recipe.RecipeSearchService;
import com.pantryscan.web.api.response.PantryRecipeResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Recipe search via API endpoints, backed by Spoonacular.
 * <p>
 * GET /api/recipes/search?ingredients=egg,rice[&profileId=1]
 *   {"recipes": [...], "skipped": [...]}: recipes using those ingredients,
 *   fewest missing first. With a profile, ingredients that break an allergy
 *   or diet are skipped (and listed), unsafe recipes are filtered out, and
 *   dislikes are ranked last. Spring splits "egg,rice" into a List on its own.
 * <p>
 * GET /api/recipes/{id}
 *   the full recipe: ingredient lines and steps.
 * <p>
 * GET /api/profiles/{id}/recipes
 *   recipes from that profile's pantry, each with our own PASS/FAIL verdict
 *   and the reasons (see PantryRecipeResponse). FAIL results are included.
 *   An empty pantry is 200 with no recipes.
 * <p>
 * Errors are JSON (ApiError): 400 no ingredients or non-numeric id, 404
 * unknown profile or recipe, 502 Spoonacular unavailable
 * (see RecipeApiExceptionHandler).
 * <p>
 * Mapped at /api (not /api/recipes) so the pantry route can live here too
 * and keep RecipeApiExceptionHandler's 400/502 handling.
 */
@RestController
@RequestMapping("/api")
public class RecipeApiController {

    private final RecipeSearchService recipes;

    public RecipeApiController(RecipeSearchService recipes) {
        this.recipes = recipes;
    }

    // required = false: a missing list reaches the service as null and comes
    // back as a 400 with a clear message, instead of Spring's generic error.
    @GetMapping("/recipes/search")
    public RecipeSearchResult search(@RequestParam(required = false) List<String> ingredients,
                                     @RequestParam(required = false) Long profileId) {
        return recipes.search(ingredients, profileId);
    }

    @GetMapping("/recipes/{id}")
    public RecipeDetails get(@PathVariable long id) {
        return recipes.get(id);
    }

    @GetMapping("/profiles/{id}/recipes")
    public PantryRecipeResponse fromPantry(@PathVariable long id) {
        return PantryRecipeResponse.from(recipes.searchFromPantry(id));
    }
}