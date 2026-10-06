package com.pantryscan.model;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.ArrayList;
import java.util.HashSet;

/*
 A recomended recipe: what it needs, how to make it, and how it's labelled.
 - Comes from <external call>

 (recipe name, List of Ingridients, list of steps to follow, tag the recipe (vegan/nut free) )

 */
public record Recipe(String name, List<String> ingredients, List<String> steps, Set<String> tags) {
    /*
    validate, normalise, and copy.
        - List.copyOf and Set.copyOf return immutable collections (nothing caller could mutate)
     */
    public Recipe {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        if (ingredients == null || ingredients.isEmpty()) {
            throw new IllegalArgumentException("a recipe needs at least one ingredient");
        }
        name = name.strip();
        // Normalising ingredients
        List<String> cleaned = new ArrayList<>();
        for (String ingredient : ingredients) {
            cleaned.add(clean(ingredient));
        }
        ingredients = List.copyOf(cleaned);

        steps = List.copyOf(steps);
        //Normalising tags
        Set<String> cleanedTags = new HashSet<>();
        for (String tag : tags) {
            cleanedTags.add(clean(tag));
        }
        tags = Set.copyOf(cleanedTags);
    }

    // does this recipe call for the ingredient? ("jalapeno" matches "jalapeño")
    public boolean requires(String ingredient) {
        return containsSame(ingredients, ingredient);
    }

    public boolean hasTag(String tag) {
        return containsSame(tags, tag);
    }

    private static boolean containsSame(Iterable<String> values, String wanted) {
        for (String value : values) {
            if (IngredientText.same(value, wanted)) {
                return true;
            }
        }
        return false;
    }


    //Checks if ingridient is missing if true add to needed ingreedient list
    public List<String> missingFrom(List<PantryItem> pantry) {
        List<String> missing = new ArrayList<>();
        for (String needed : ingredients) {
            if (!pantryHas(pantry, needed)) {
                missing.add(needed);
            }
        }
        return List.copyOf(missing);
    }

    // any item in the pantry list this ingredient?
    private static boolean pantryHas(List<PantryItem> pantry, String ingredient) {
        for (PantryItem item : pantry) {
            if (item.hasIngredient(ingredient)) {
                return true;
            }
        }
        return false;
    }

    /*
     Validate and tidy for STORING: trimmed and lower-case, accents kept so the
     UI shows "crème fraîche". Comparisons go through IngredientText instead.
     */
    private static String clean(String s) {
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException("blank ingredient or tag");
        }
        return s.strip().toLowerCase(Locale.ROOT);
    }
}