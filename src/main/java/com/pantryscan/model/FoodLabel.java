package com.pantryscan.model;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 Everything the safety check knows about one thing you might eat -- a scanned
 product OR a line from a recipe -- in one shape, so every Restriction checks
 both the same way.

   name           -> what to call it in a verdict ("Nutella", "worcestershire sauce")
   ingredientText -> what it IS made of
   mayContainText -> the "may contain traces of ..." part of the label, split off
                     so diets can ignore it while allergies don't
   declared       -> allergens the label/Open Food Facts says it contains
   traces         -> allergens the label/Open Food Facts says it MAY contain

 A product with no ingredient text is "unknown", not "clean": see hasIngredientList().
 */
public record FoodLabel(String name, String ingredientText, String mayContainText,
                        Set<Allergen> declared, Set<Allergen> traces) {

    /*
     Where the cross-contamination warning starts. Labels put it last, so
     everything from the first match onwards counts as "may contain".
     */
    private static final Pattern MAY_CONTAIN = Pattern.compile(
            "\\b(may (also )?contain"
                    + "|traces? of"
                    + "|(made|produced|manufactured|processed|packed|packaged) (in|on) (a |the )?"
                    + "(shared )?(facility|factory|site|equipment|line)"
                    + "|shared (equipment|facility|line)"
                    + "|same (equipment|facility|line))");

    public FoodLabel {
        name = name == null ? "" : name.strip();
        ingredientText = ingredientText == null ? "" : ingredientText;
        mayContainText = mayContainText == null ? "" : mayContainText;
        declared = declared.isEmpty() ? Set.of() : Set.copyOf(declared);
        traces = traces.isEmpty() ? Set.of() : Set.copyOf(traces);
    }

    // A scanned or hand-entered pantry product.
    public static FoodLabel of(PantryItem item) {
        String[] parts = split(String.join(", ", item.getIngredients()));
        return new FoodLabel(item.getName(), parts[0], parts[1],
                item.getDeclaredAllergens(), item.getDeclaredTraces());
    }

    /*
     One ingredient line from a recipe, e.g. "2 tbsp worcestershire sauce".
     The line itself is the ingredient text; nothing is declared.
     */
    public static FoodLabel ofRecipeIngredient(String ingredient) {
        String[] parts = split(ingredient);
        return new FoodLabel(ingredient, parts[0], parts[1], Set.of(), Set.of());
    }

    /*
     False when we don't know what's in it (Open Food Facts had no ingredient
     text). Then a hard restriction can't be confirmed, and the check fails
     closed -- even if some allergens are declared, because that list may be
     incomplete.
     */
    public boolean hasIngredientList() {
        return !ingredientText.isBlank();
    }

    // [ingredients, may-contain]
    static String[] split(String text) {
        if (text == null) {
            return new String[] {"", ""};
        }
        // NOT IngredientText.normalise: stripping accents can change the
        // length, and m.start() must line up with the original text.
        // toLowerCase(ROOT) keeps the indexes the same.
        Matcher m = MAY_CONTAIN.matcher(text.toLowerCase(Locale.ROOT));
        if (!m.find()) {
            return new String[] {text, ""};
        }
        return new String[] {text.substring(0, m.start()), text.substring(m.start())};
    }
}
