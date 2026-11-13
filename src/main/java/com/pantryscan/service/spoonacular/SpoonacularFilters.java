package com.pantryscan.service.spoonacular;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/*
 A user's HARD restrictions translated into Spoonacular search parameters,
 so unsafe recipes are filtered out before they ever reach us.

   intolerances       -> Spoonacular's fixed list (dairy, egg, gluten, ...)
   diets              -> Spoonacular diet names; all must hold (sent comma-joined = AND)
   excludeIngredients -> allergens Spoonacular has no intolerance for

 Dislikes are deliberately NOT sent: they're soft in our model (rank lower,
 never remove), and excludeIngredients would make them hard.

 KOSHER and HALAL have no Spoonacular equivalent; same gap as DietRestriction.

 Lists are sorted so the same profile always builds the same URL.
 */
public record SpoonacularFilters(List<String> intolerances, List<String> diets,
                                 List<String> excludeIngredients) {

    public SpoonacularFilters {
        intolerances = List.copyOf(intolerances);
        diets = List.copyOf(diets);
        excludeIngredients = List.copyOf(excludeIngredients);
    }

    // no profile -> search without filters
    public static SpoonacularFilters none() {
        return new SpoonacularFilters(List.of(), List.of(), List.of());
    }

    public static SpoonacularFilters from(UserProfile profile) {
        Set<String> intolerances = new TreeSet<>();
        Set<String> diets = new TreeSet<>();
        Set<String> excludes = new TreeSet<>();

        for (Restriction r : profile.getHardRestrictions()) {
            switch (r.kind()) {
                case ALLERGEN -> addAllergen(Allergen.valueOf(r.value()), intolerances, excludes);
                case DIET -> addDiet(DietType.valueOf(r.value()), diets, intolerances, excludes);
                case DISLIKE -> { } // soft, never a hard restriction
            }
        }
        return new SpoonacularFilters(List.copyOf(intolerances), List.copyOf(diets), List.copyOf(excludes));
    }

    private static void addAllergen(Allergen allergen, Set<String> intolerances, Set<String> excludes) {
        String intolerance = switch (allergen) {
            case PEANUTS -> "peanut";
            case TREE_NUTS -> "tree nut";
            case MILK -> "dairy";
            case EGGS -> "egg";
            case FISH -> "seafood";
            case CRUSTACEANS, MOLLUSCS -> "shellfish";
            case SOY -> "soy";
            case GLUTEN -> "gluten";
            case SESAME -> "sesame";
            case SULPHITES -> "sulfite";
            case MUSTARD, CELERY, LUPIN -> null;
        };
        if (intolerance != null) {
            intolerances.add(intolerance);
        } else {
            // no intolerance for these: exclude the ingredient by name instead
            excludes.add(allergen.displayName());
        }
    }

    private static void addDiet(DietType diet, Set<String> diets, Set<String> intolerances, Set<String> excludes) {
        switch (diet) {
            case VEGAN -> diets.add("vegan");
            case VEGETARIAN -> diets.add("vegetarian");
            case PESCATARIAN -> diets.add("pescetarian"); // Spoonacular's spelling
            case GLUTEN_FREE -> diets.add("gluten free");
            // not diets in Spoonacular, but they map onto its intolerances
            case DAIRY_FREE -> addAllergen(Allergen.MILK, intolerances, excludes);
            case NUT_FREE -> {
                addAllergen(Allergen.PEANUTS, intolerances, excludes);
                addAllergen(Allergen.TREE_NUTS, intolerances, excludes);
            }
            case KOSHER, HALAL -> { } // no equivalent, see class comment
        }
    }
}