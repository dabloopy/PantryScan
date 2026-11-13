package com.pantryscan.service.recipe;

import com.pantryscan.model.FoodLabel;
import com.pantryscan.model.IngredientText;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Recipe;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Violation;
import com.pantryscan.repository.PantryItemRepository;
import com.pantryscan.service.profile.UserProfileService;
import com.pantryscan.service.safety.SafetyChecker;
import com.pantryscan.service.safety.SafetyVerdict;
import com.pantryscan.service.spoonacular.SpoonacularClient;
import com.pantryscan.service.spoonacular.SpoonacularFilters;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/*
 Use cases for finding recipes: search by ingredients (optionally for a
 profile), search from a profile's pantry, and open one recipe.

 From the pantry, Spoonacular's filters are not trusted on their own: each
 result's full recipe goes through SafetyChecker, with the pantry labels.

 With a profile:
   ingredients that break an allergy/diet   -> left out of the search, reported as skipped
   hard restrictions (allergies, diets)     -> Spoonacular filters recipes on them
   soft restrictions (dislikes)             -> kept, marked, and ranked last

 This is the plain rule-based ranking; the AI ranker will sit on top later.
 */
@Service
public class RecipeSearchService {

    /*
     Pantry results: PASS first, then fewest dislikes (same as search()),
     then fewest missing ingredients, then title.
     */
    static final Comparator<RecipeMatch> PANTRY_ORDER =
            Comparator.comparing((RecipeMatch m) -> !m.passed())
                    .thenComparingInt(m -> m.recipe().dislikedIngredients().size())
                    .thenComparingInt(m -> m.recipe().missedIngredients().size())
                    .thenComparing(m -> m.recipe().title(), String.CASE_INSENSITIVE_ORDER);

    // a profile with no allergies or diets: every recipe passes
    private static final SafetyVerdict NOTHING_TO_CHECK =
            new SafetyVerdict(SafetyVerdict.Status.PASS, List.of(), List.of());

    private final SpoonacularClient spoonacular;
    private final UserProfileService profiles;
    private final PantryItemRepository pantryItems;
    private final SafetyChecker safety;

    public RecipeSearchService(SpoonacularClient spoonacular, UserProfileService profiles,
                               PantryItemRepository pantryItems, SafetyChecker safety) {
        this.spoonacular = spoonacular;
        this.profiles = profiles;
        this.pantryItems = pantryItems;
        this.safety = safety;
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
        return searchFor(cleaned, profiles.get(profileId));
    }

    /**
     * Recipes from this profile's pantry, each checked by SafetyChecker
     * against the full recipe AND the pantry labels behind its lines.
     * <p>
     * FAIL results stay in the list (with why) so the page can explain them;
     * PantryRecipeResult.passing() is what the agent gets. An empty pantry is
     * an empty result, not an error. ProfileNotFoundException for an unknown
     * profile; SpoonacularException if Spoonacular can't be reached.
     */
    public PantryRecipeResult searchFromPantry(long profileId) {
        UserProfile profile = profiles.get(profileId);
        List<PantryItem> pantry = pantryItems.findByUser(profileId);
        if (pantry.isEmpty()) {
            return PantryRecipeResult.empty();
        }
        // hand-entered items without ingredients already use the name as one
        List<String> names = new ArrayList<>();
        for (PantryItem item : pantry) {
            names.add(item.getName());
        }
        RecipeSearchResult found = searchFor(clean(names), profile);

        List<RecipeMatch> matches = new ArrayList<>();
        Set<Restriction> hard = profile.getHardRestrictions();
        if (hard.isEmpty()) {
            // nothing to check, so don't spend quota on details
            for (RecipeSummary recipe : found.recipes()) {
                matches.add(new RecipeMatch(recipe, NOTHING_TO_CHECK));
            }
        } else {
            Map<Long, RecipeDetails> details = spoonacular.getRecipes(ids(found.recipes()));
            for (RecipeSummary recipe : found.recipes()) {
                matches.add(new RecipeMatch(recipe, verdict(recipe, details.get(recipe.id()), profile, pantry)));
            }
        }
        matches.sort(PANTRY_ORDER);
        return new PantryRecipeResult(matches, found.skipped());
    }

    public RecipeDetails get(long id) {
        return spoonacular.getRecipe(id).orElseThrow(() -> new RecipeNotFoundException(id));
    }

    // cleaned ingredients, known profile: skip conflicts, filter, rank by dislikes
    private RecipeSearchResult searchFor(List<String> cleaned, UserProfile profile) {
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

    /*
     The full recipe through SafetyChecker (3-arg: pantry labels too). If the
     details are missing or list no ingredients we can't check it, and an
     unchecked recipe must never look safe: FAIL with NO_INFO for every hard
     rule, same as a product with no ingredient list.
     */
    private SafetyVerdict verdict(RecipeSummary summary, RecipeDetails details,
                                  UserProfile profile, List<PantryItem> pantry) {
        if (details == null || details.ingredients().isEmpty()) {
            List<Violation> problems = new ArrayList<>();
            for (Restriction rule : profile.getHardRestrictions()) {
                problems.add(new Violation(rule, summary.title(), Violation.Reason.NO_INFO,
                        "couldn't load this recipe's ingredients, so it can't be checked"));
            }
            problems.sort(Comparator.comparing((Violation v) -> v.restriction().kind())
                    .thenComparing(v -> v.restriction().value()));
            return new SafetyVerdict(SafetyVerdict.Status.FAIL, problems, List.of());
        }
        Recipe recipe = new Recipe(details.title(), details.ingredients(), details.steps(), Set.of());
        return safety.check(recipe, profile, pantry);
    }

    private static List<Long> ids(List<RecipeSummary> recipes) {
        List<Long> ids = new ArrayList<>();
        for (RecipeSummary r : recipes) {
            ids.add(r.id());
        }
        return ids;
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
