package com.pantryscan.model;

import java.util.List;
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
            cleaned.add(normalise(ingredient));
        }
        ingredients = List.copyOf(cleaned);

        steps = List.copyOf(steps);
        //Normalising tags
        Set<String> cleanedTags = new HashSet<>();
        for (String tag : tags) {
            cleanedTags.add(normalise(tag));
        }
        tags = Set.copyOf(cleanedTags);
    }

    // does this recipe call for the ingredient?
    public boolean requires(String ingredient) {
        return ingredients.contains(normalise(ingredient));
    }

    public boolean hasTag(String tag) {
        return tags.contains(normalise(tag));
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

    private static String normalise(String s) {
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException("blank ingredient or tag");
        }
        return s.strip().toLowerCase();
    }
}