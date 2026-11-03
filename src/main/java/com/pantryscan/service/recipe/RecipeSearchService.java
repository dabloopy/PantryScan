package com.pantryscan.service.recipe;

import com.pantryscan.model.FoodLabel;
import com.pantryscan.model.IngredientText;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Violation;
import com.pantryscan.service.profile.UserProfileService;
import com.pantryscan.service.spoonacular.SpoonacularClient;
import com.pantryscan.service.spoonacular.SpoonacularFilters;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/*
 Use cases for finding recipes: search by ingredients (optionally for a
 profile) and open one recipe.

 With a profile:
   ingredients that break an allergy/diet   -> left out of the search, reported as skipped
   hard restrictions (allergies, diets)     -> Spoonacular filters recipes on them
   soft restrictions (dislikes)             -> kept, marked, and ranked last

 This is the plain rule-based ranking; the AI ranker will sit on top later.
 */
@Service
public class RecipeSearchService {

    private final SpoonacularClient spoonacular;
    private final UserProfileService profiles;

    public RecipeSearchService(SpoonacularClient spoonacular, UserProfileService profiles) {
        this.spoonacular = spoonacular;
        this.profiles = profiles;
    }

    /**
     * Recipes using these ingredients. profileId may be null (no filtering).
     * Throws IllegalArgumentException if no usable ingredient is given, and
     * ProfileNotFoundException for an unknown profile.
     */
    public RecipeSearchResult search(List<String> ingredients, Long profileId) {
        List<String> cleaned = clean(ingredients);
        if (profileId == null) {
            return new RecipeSearchResult(
                    spoonacular.searchByIngredients(cleaned, SpoonacularFilters.none()), List.of());
        }
        UserProfile profile = profiles.get(profileId);

        List<String> usable = new ArrayList<>();
        List<RecipeSearchResult.Skipped> skipped = new ArrayList<>();
        for (String ingredient : cleaned) {
            Optional<Violation> v = hardViolation(profile, ingredient);
            if (v.isPresent()) {
                skipped.add(new RecipeSearchResult.Skipped(ingredient, v.get().detail(),
                        v.get().restriction().describe()));
            } else {
                usable.add(ingredient);
            }
        }
        // everything conflicted: nothing safe to search with, so don't spend quota
        if (usable.isEmpty()) {
            return new RecipeSearchResult(List.of(), skipped);
        }
        List<RecipeSummary> found = spoonacular.searchByIngredients(usable, SpoonacularFilters.from(profile));
        return new RecipeSearchResult(rankByDislikes(found, dislikes(profile)), skipped);
    }

    public RecipeDetails get(long id) {
        return spoonacular.getRecipe(id).orElseThrow(() -> new RecipeNotFoundException(id));
    }

    /*
     Normalised (IngredientText), blanks dropped, duplicates removed, order kept:
       [" Eggs", "eggs", "", "Jalapeño"] -> ["eggs", "jalapeno"]
     */
    static List<String> clean(List<String> ingredients) {
        Set<String> out = new LinkedHashSet<>();
        if (ingredients != null) {
            for (String i : ingredients) {
                String n = IngredientText.normalise(i);
                if (!n.isBlank()) {
                    out.add(n);
                }
            }
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("at least one ingredient is required");
        }
        return List.copyOf(out);
    }

    // the first allergy/diet this ingredient breaks, checked the same way as a recipe line
    private static Optional<Violation> hardViolation(UserProfile profile, String ingredient) {
        FoodLabel label = FoodLabel.ofRecipeIngredient(ingredient);
        for (Restriction r : profile.getHardRestrictions()) {
            Optional<Violation> v = r.check(label);
            if (v.isPresent()) {
                return v;
            }
        }
        return Optional.empty();
    }

    private static List<String> dislikes(UserProfile profile) {
        List<String> out = new ArrayList<>();
        for (Restriction r : profile.getSoftRestrictions()) {
            if (r.kind() == Restriction.Kind.DISLIKE) {
                out.add(r.value());
            }
        }
        return out;
    }

    /*
     Marks each recipe with the dislikes it contains, then puts recipes with
     fewer dislikes first. List.sort is stable, so within each group the
     order Spoonacular gave (fewest missing ingredients) is kept.
     */
    static List<RecipeSummary> rankByDislikes(List<RecipeSummary> recipes, List<String> dislikes) {
        List<RecipeSummary> marked = new ArrayList<>();
        for (RecipeSummary recipe : recipes) {
            marked.add(recipe.withDisliked(dislikedIn(recipe, dislikes)));
        }
        marked.sort(Comparator.comparingInt(r -> r.dislikedIngredients().size()));
        return marked;
    }

    // checks the plain names AND the recipe lines: the names are auto-parsed
    // and can drop words ("bread crumbs or corn meal" -> "corn meal")
    private static List<String> dislikedIn(RecipeSummary recipe, List<String> dislikes) {
        List<String> all = new ArrayList<>(recipe.usedIngredients());
        all.addAll(recipe.missedIngredients());
        all.addAll(recipe.ingredientLines());

        List<String> found = new ArrayList<>();
        for (String dislike : dislikes) {
            for (String ingredient : all) {
                if (IngredientText.mentions(ingredient, dislike)) {
                    found.add(dislike);
                    break;
                }
            }
        }
        return found;
    }
}
