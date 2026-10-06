package com.pantryscan.model;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/*
 Finds a keyword inside free ingredient text, and says WHICH keyword it found
 (so a verdict can name the problem, not just say "no").

 Plain substring search on purpose. A safety check should err towards false
 alarms, and substring catches compounds that whole-word search misses
 ("buttermilk", "cornbread", "breadcrumbs"). The cost is false alarms
 ("eggplant" contains "egg"), which are handled by two kinds of masks that
 blank out text BEFORE the search runs:

   falseFriends -> exact phrases that look like the allergen but aren't:
                   "eggplant", "coconut milk", "buckwheat", "peanut butter" (for milk)
   freeFrom     -> "<word>-free" / "<word> free" blanks that whole ingredient,
                   up to the next comma or bracket: "gluten-free pasta"

 Order matters: masks first, then search. Only ever add a false friend when
 you're sure the phrase can never contain the allergen.
 */
public final class IngredientMatcher {

    // One ingredient ends at a comma, semicolon or bracket.
    private static final String REST_OF_INGREDIENT = "[^,;()\\[\\]]*";

    private final List<String> terms;
    private final List<String> falseFriends;
    private final List<Pattern> freeFrom;

    public IngredientMatcher(List<String> terms, List<String> falseFriends, List<String> freeFromWords) {
        this.terms = normaliseAll(terms);
        // Longest first, so "coconut milk powder" is masked before "coconut milk".
        List<String> friends = new ArrayList<>(normaliseAll(falseFriends));
        friends.sort((a, b) -> b.length() - a.length());
        this.falseFriends = List.copyOf(friends);
        List<Pattern> patterns = new ArrayList<>();
        for (String word : normaliseAll(freeFromWords)) {
            patterns.add(Pattern.compile(
                    "\\b" + Pattern.quote(word) + "s?[\\s-]*free\\b" + REST_OF_INGREDIENT));
        }
        this.freeFrom = List.copyOf(patterns);
    }

    public static IngredientMatcher of(List<String> terms) {
        return new IngredientMatcher(terms, List.of(), List.of());
    }

    /*
     The word in the text that matched, or empty. Returns the whole word, not
     just the keyword, so evidence reads "soya" / "buttermilk" rather than
     "soy" / "milk". Null/blank text finds nothing.
     */
    public Optional<String> findIn(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String masked = mask(normalise(text));
        for (String term : terms) {
            int at = masked.indexOf(term);
            if (at >= 0) {
                return Optional.of(wholeWord(masked, at, at + term.length()));
            }
        }
        return Optional.empty();
    }

    private static String wholeWord(String text, int start, int end) {
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) {
            start--;
        }
        while (end < text.length() && Character.isLetter(text.charAt(end))) {
            end++;
        }
        return text.substring(start, end);
    }

    public List<String> terms() {
        return terms;
    }

    private String mask(String text) {
        for (Pattern pattern : freeFrom) {
            text = pattern.matcher(text).replaceAll(" ");
        }
        for (String phrase : falseFriends) {
            text = text.replace(phrase, " ");
        }
        return text;
    }

    /*
     Lower-case, strip accents ("crème fraîche" -> "creme fraiche"), and turn
     curly apostrophes into straight ones, so keywords only need one spelling.
     */
    static String normalise(String text) {
        String stripped = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return stripped.toLowerCase(Locale.ROOT).replace('’', '\'');
    }

    private static List<String> normaliseAll(List<String> words) {
        List<String> out = new ArrayList<>();
        for (String word : words) {
            out.add(normalise(word.strip()));
        }
        return List.copyOf(out);
    }
}
