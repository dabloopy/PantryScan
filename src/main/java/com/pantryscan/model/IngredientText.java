package com.pantryscan.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/*
 The ONE way we turn ingredient text into something comparable.
 Every "is this the same ingredient?" check goes through here, so the safety
 checker, recipes and the pantry can never disagree about it.

   "  Crème Fraîche " -> "creme fraiche"
   "Jalapeño"         -> "jalapeno"
   "Baker’s yeast"    -> "baker's yeast"

 Use it for COMPARING, not for storing or showing: keep the original text for
 the UI ("crème fraîche" reads better than "creme fraiche").

 Not safe for finding positions in the original text: stripping accents can
 change the length (see FoodLabel.split).
 */
public final class IngredientText {

    // Combining marks left behind once "é" is decomposed into "e" + "´".
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");

    private IngredientText() {}

    // Trimmed, lower-case, no accents, straight apostrophes. Null becomes "".
    public static String normalise(String text) {
        if (text == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(text.strip(), Normalizer.Form.NFD);
        return ACCENTS.matcher(decomposed).replaceAll("")
                .toLowerCase(Locale.ROOT)
                .replace('’', '\'');
    }

    // Does the text mention this ingredient? Both sides normalised.
    public static boolean mentions(String text, String ingredient) {
        return normalise(text).contains(normalise(ingredient));
    }

    // Are these the same ingredient? Both sides normalised.
    public static boolean same(String a, String b) {
        return normalise(a).equals(normalise(b));
    }
}
