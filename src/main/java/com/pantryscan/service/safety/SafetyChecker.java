package com.pantryscan.service.safety;

import com.pantryscan.model.FoodLabel;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Recipe;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Violation;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/*
 The allergy and diet gate. Plain, deterministic code: the AI never decides
 whether something is safe, it only ever sees recipes that PASS here.

 What it checks, for every restriction on the profile:
   - each recipe ingredient line ("2 tbsp worcestershire sauce")
   - each pantry product that the line will be made from (its label,
     declared allergens, "may contain" traces) -- if a pantry is given
   - a single pantry product on its own (for "can I eat this?" on a scan)

 What it does NOT trust: the recipe's own tags. A recipe tagged "vegan" that
 lists honey still fails a vegan.

 Every problem is collected (not just the first), so the UI can show them all.
 */
@Component
public class SafetyChecker {

    // Stable order for restrictions -> same input, same verdict text, every time.
    private static final Comparator<Restriction> ORDER =
            Comparator.comparing(Restriction::kind).thenComparing(Restriction::value);

    public SafetyVerdict check(Recipe recipe, UserProfile profile) {
        return check(recipe, profile, List.of());
    }

    /*
     Checks each recipe ingredient line, plus any pantry product that matches
     it by name. A product match matters because the label knows more than
     the recipe: "chocolate spread" says nothing, the Nutella label says milk.
     */
    public SafetyVerdict check(Recipe recipe, UserProfile profile, List<PantryItem> pantry) {
        List<Restriction> rules = sorted(profile);
        List<Violation> problems = new ArrayList<>();
        List<Violation> warnings = new ArrayList<>();
        for (String ingredient : recipe.ingredients()) {
            apply(rules, FoodLabel.ofRecipeIngredient(ingredient), problems, warnings);
            for (PantryItem item : pantry) {
                if (sameFood(ingredient, item)) {
                    apply(rules, FoodLabel.of(item), problems, warnings);
                }
            }
        }
        return SafetyVerdict.of(problems, warnings);
    }

    // "Can I eat this product?" -- e.g. straight after a barcode scan.
    public SafetyVerdict check(PantryItem item, UserProfile profile) {
        List<Violation> problems = new ArrayList<>();
        List<Violation> warnings = new ArrayList<>();
        apply(sorted(profile), FoodLabel.of(item), problems, warnings);
        return SafetyVerdict.of(problems, warnings);
    }

    private static void apply(List<Restriction> rules, FoodLabel food,
                              List<Violation> problems, List<Violation> warnings) {
        for (Restriction rule : rules) {
            Optional<Violation> v = rule.check(food);
            if (v.isPresent()) {
                (rule.isHard() ? problems : warnings).add(v.get());
            }
        }
    }

    private static List<Restriction> sorted(UserProfile profile) {
        List<Restriction> rules = new ArrayList<>(profile.getRestrictions());
        rules.sort(ORDER);
        return rules;
    }

    /*
     Is this pantry product what the recipe line refers to? Name match either
     way round: "nutella" ~ "Nutella", "2 tbsp peanut butter" ~ "Peanut butter".
     Deliberately loose -- a wrong match can only add problems, not hide them.
     */
    private static boolean sameFood(String ingredient, PantryItem item) {
        String line = ingredient.toLowerCase(Locale.ROOT);
        String name = item.getName().toLowerCase(Locale.ROOT);
        return line.contains(name) || name.contains(line);
    }
}
