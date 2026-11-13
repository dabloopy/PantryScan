package com.pantryscan.service.spoonacular;

import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts Spoonacular responses into our own recipe types, so nothing
 * outside this package depends on Spoonacular's JSON shape.
 * <p>
 * Every list or field may be missing in the JSON: missing lists become
 * empty, missing ingredient names are skipped.
 */
public final class SpoonacularMapper {

    private static final String UNTITLED = "Untitled recipe";

    private SpoonacularMapper() {}

    public static List<RecipeSummary> toSummaries(SpoonacularSearchResponse response) {
        List<RecipeSummary> out = new ArrayList<>();
        if (response == null || response.results() == null) {
            return out;
        }
        for (SpoonacularSearchResponse.Result r : response.results()) {
            List<String> lines = searchLines(r.usedIngredients());
            lines.addAll(searchLines(r.missedIngredients()));
            out.add(new RecipeSummary(r.id(), title(r.title()), r.image(), r.readyInMinutes(),
                    names(r.usedIngredients()), names(r.missedIngredients()), lines, List.of()));
        }
        return out;
    }

    public static RecipeDetails toDetails(SpoonacularRecipeResponse r) {
        return new RecipeDetails(r.id(), title(r.title()), r.image(), r.readyInMinutes(),
                r.servings(), r.sourceUrl(), lines(r.extendedIngredients()), steps(r.analyzedInstructions()));
    }

    private static String title(String title) {
        return title == null || title.isBlank() ? UNTITLED : title.strip();
    }

    // plain ingredient names ("butter"), for matching against pantry and dislikes
    private static List<String> names(List<SpoonacularSearchResponse.Ingredient> ingredients) {
        List<String> out = new ArrayList<>();
        if (ingredients == null) {
            return out;
        }
        for (SpoonacularSearchResponse.Ingredient i : ingredients) {
            if (i != null && i.name() != null && !i.name().isBlank()) {
                out.add(i.name().strip());
            }
        }
        return out;
    }

    // recipe lines as written ("1 tbsp butter"), from a search result
    private static List<String> searchLines(List<SpoonacularSearchResponse.Ingredient> ingredients) {
        List<String> out = new ArrayList<>();
        if (ingredients == null) {
            return out;
        }
        for (SpoonacularSearchResponse.Ingredient i : ingredients) {
            if (i != null) {
                addLine(out, i.name(), i.original());
            }
        }
        return out;
    }

    // recipe lines as written ("1 tbsp butter"), from a full recipe
    private static List<String> lines(List<SpoonacularRecipeResponse.Ingredient> ingredients) {
        List<String> out = new ArrayList<>();
        if (ingredients == null) {
            return out;
        }
        for (SpoonacularRecipeResponse.Ingredient i : ingredients) {
            if (i != null) {
                addLine(out, i.name(), i.original());
            }
        }
        return out;
    }

    // the original line, or the plain name if there isn't one; blanks skipped
    private static void addLine(List<String> out, String name, String original) {
        String line = original != null && !original.isBlank() ? original : name;
        if (line != null && !line.isBlank()) {
            out.add(line.strip());
        }
    }

    // every section's steps, in order, flattened into one list
    private static List<String> steps(List<SpoonacularRecipeResponse.Instructions> sections) {
        List<String> out = new ArrayList<>();
        if (sections == null) {
            return out;
        }
        for (SpoonacularRecipeResponse.Instructions section : sections) {
            if (section == null || section.steps() == null) {
                continue;
            }
            for (SpoonacularRecipeResponse.Step s : section.steps()) {
                if (s != null && s.step() != null && !s.step().isBlank()) {
                    out.add(s.step().strip());
                }
            }
        }
        return out;
    }
}