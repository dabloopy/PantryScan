package com.pantryscan.model;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/*
 Rule a user has about food and how to check an item against it
 - constraint engine loop over a Set<Restriction> without knowing which kinds are in it
 - subclasses nested so nothing outside this file needs to name them
 - check(FoodLabel) returns a Violation naming the broken spot (which food,
   which word, and why), so the safety verdict can tell the user
    **KOSHER and HALAL still can't be checked -- see DietRestriction**
 */
public abstract sealed class Restriction
        permits Restriction.AllergenRestriction,
        Restriction.DietRestriction,
        Restriction.DislikedIngredient {

    // --- the contract every restriction fulfils ---

    /*
     Does this food break the rule? If so, say how (the evidence a verdict shows).
     Works the same for a scanned product and a recipe ingredient line.
     */
    public abstract Optional<Violation> check(FoodLabel food);

    //does  item break the rule?
    public final boolean isViolatedBy(PantryItem item) {
        return check(FoodLabel.of(item)).isPresent();
    }

    /*
     Hard: violating it excludes the item entirely (allergies, diets).
     Soft: violating it only lowers a recipe's rank (dislikes).
     */
    public abstract boolean isHard();

    //for the UI and for verdict explanations
    public abstract String describe();

    /*
     Storage form: every restriction flattens to a {kind, value} pair
     (see the restrictions JSONB column in V1__create_core_tables.sql).
       ALLERGEN -> an Allergen name    e.g. "PEANUTS"
       DIET     -> a DietType name     e.g. "VEGAN"
       DISLIKE  -> the ingredient text e.g. "cilantro"
     of(kind, value) is the reverse, so of(r.kind(), r.value()).equals(r)
     */
    public enum Kind { ALLERGEN, DIET, DISLIKE }

    public abstract Kind kind();

    public abstract String value();

    public static Restriction of(Kind kind, String value) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(value, "value");
        return switch (kind) {
            case ALLERGEN -> allergy(Allergen.valueOf(value));
            case DIET -> diet(DietType.valueOf(value));
            case DISLIKE -> dislike(value);
        };
    }

    // Restriction <type> creations of new ones

    public static Restriction allergy(Allergen allergen) {
        return new AllergenRestriction(allergen);
    }

    public static Restriction diet(DietType diet) {
        return new DietRestriction(diet);
    }

    public static Restriction dislike(String ingredient) {
        return new DislikedIngredient(ingredient);
    }

    @Override
    public String toString() {
        return describe();
    }

    // --- helpers shared by the subclasses ---

    Optional<Violation> found(FoodLabel food, Violation.Reason reason, String detail) {
        return Optional.of(new Violation(this, food.name(), reason, detail));
    }

    // "may contain" from either the label's trace list or the label's text
    static Optional<Violation> mayContain(Restriction rule, FoodLabel food, Allergen allergen) {
        if (food.traces().contains(allergen)) {
            return rule.found(food, Violation.Reason.MAY_CONTAIN,
                    "may contain traces of " + allergen.displayName());
        }
        Optional<String> word = allergen.findIn(food.mayContainText());
        if (word.isPresent()) {
            return rule.found(food, Violation.Reason.MAY_CONTAIN,
                    "may contain " + allergen.displayName() + " ('" + word.get() + "')");
        }
        return Optional.empty();
    }

    // --Using Subclasses so each holds exactly one of data and check--
    // I might change later since i see an issue in finding a broken spot or adding allergies/diets

    /*The "allergic to <INGREDIENT> " class:
        - "I am allergic to X."
        Violated if the item declares X or any of X's keywords appear in the ingredient list

     */
    static final class AllergenRestriction extends Restriction {

        private final Allergen allergen;

        private AllergenRestriction(Allergen allergen) {
            this.allergen = Objects.requireNonNull(allergen, "allergen");
        }

        /*
         Checked in order of certainty: label, ingredient text, "may contain",
         then "we don't know". Allergies count cross-contamination: a peanut
         allergy fails on "may contain traces of peanuts".
         */
        @Override
        public Optional<Violation> check(FoodLabel food) {
            String name = allergen.displayName();
            if (food.declared().contains(allergen)) {
                return found(food, Violation.Reason.DECLARED, "label declares " + name);
            }
            Optional<String> word = allergen.findIn(food.ingredientText());
            if (word.isPresent()) {
                return found(food, Violation.Reason.INGREDIENT,
                        "contains " + name + " ('" + word.get() + "')");
            }
            Optional<Violation> trace = mayContain(this, food, allergen);
            if (trace.isPresent()) {
                return trace;
            }
            if (!food.hasIngredientList()) {
                return found(food, Violation.Reason.NO_INFO,
                        "no ingredient list, so " + name + " can't be ruled out");
            }
            return Optional.empty();
        }

        @Override
        public boolean isHard() {
            return true;
        }

        @Override
        public String describe() {
            return "allergic to " + allergen.displayName();
        }

        @Override
        public Kind kind() {
            return Kind.ALLERGEN;
        }

        @Override
        public String value() {
            return allergen.name();
        }

        // equals/hashCode so a Set<Restriction>
        // holds "allergic to <>" once doesnt matter # of times user adds it
        @Override
        public boolean equals(Object o) {
            return o instanceof AllergenRestriction other && allergen == other.allergen;
        }

        @Override
        public int hashCode() {
            return Objects.hash("allergen", allergen);
        }
    }

    /*
    The "I follow <DIET>" class
        Each diet maps to allergens it forbids
        Also adding meat related diets (PESCATARIAN, ) or meat ristriction (VEGAN), a keyword list
     */
    static final class DietRestriction extends Restriction {

        private static final IngredientMatcher MEAT = new IngredientMatcher(
                List.of("beef", "pork", "chicken", "turkey", "lamb", "mutton", "veal",
                        "venison", "goat", "rabbit", "duck", "goose", "bacon", "ham",
                        "prosciutto", "pancetta", "salami", "pepperoni", "chorizo",
                        "sausage", "hot dog", "jerky", "meat", "gelatin", "gelatine",
                        "lard", "suet", "tallow", "collagen", "bone broth", "bone marrow",
                        "foie gras"),
                // look like meat words, aren't meat
                List.of("graham", "champagne", "chamomile", "champignon", "hamachi",
                        "collard", "beefsteak tomato", "lamb's lettuce", "goat cheese",
                        "goat's cheese", "goat milk", "goat's milk", "duck sauce",
                        "meatless", "coconut meat", "nutmeat", "chicken of the woods",
                        "vegan sausage", "vegetarian sausage", "veggie sausage",
                        "plant-based meat", "vegan meat"),
                List.of("meat"));

        // Not meat or fish, but not vegan either.
        private static final IngredientMatcher OTHER_ANIMAL = new IngredientMatcher(
                List.of("honey", "beeswax", "carmine", "cochineal", "shellac",
                        "isinglass", "royal jelly", "propolis", "lanolin", "e120", "e904"),
                List.of("honeydew", "honeycrisp", "honeysuckle", "vegan honey"),
                List.of());

        private static final Set<Allergen> SEAFOOD =
                EnumSet.of(Allergen.FISH, Allergen.CRUSTACEANS, Allergen.MOLLUSCS);

        private final DietType diet;

        private DietRestriction(DietType diet) {
            this.diet = Objects.requireNonNull(diet, "diet");
        }

        /*
         What each diet rules out:
           allergens -> reuse the allergen keyword lists (vegan rules out milk & eggs)
           words     -> extra word lists (meat, honey)
           traces    -> does "may contain" count? Yes for diets people follow for
                        medical reasons (gluten free for coeliacs, dairy/nut free);
                        no for ethical diets (a vegan can eat "may contain milk").
         */
        private Set<Allergen> allergens() {
            return switch (diet) {
                case VEGAN -> EnumSet.of(Allergen.MILK, Allergen.EGGS,
                        Allergen.FISH, Allergen.CRUSTACEANS, Allergen.MOLLUSCS);
                case VEGETARIAN -> SEAFOOD;
                case GLUTEN_FREE -> EnumSet.of(Allergen.GLUTEN);
                case DAIRY_FREE -> EnumSet.of(Allergen.MILK);
                case NUT_FREE -> EnumSet.of(Allergen.PEANUTS, Allergen.TREE_NUTS);
                case PESCATARIAN, KOSHER, HALAL -> Set.of();
            };
        }

        private List<IngredientMatcher> words() {
            return switch (diet) {
                case VEGAN -> List.of(MEAT, OTHER_ANIMAL);
                case VEGETARIAN, PESCATARIAN -> List.of(MEAT);
                default -> List.of();
            };
        }

        private boolean tracesCount() {
            return diet == DietType.GLUTEN_FREE
                    || diet == DietType.DAIRY_FREE
                    || diet == DietType.NUT_FREE;
        }

        @Override
        public Optional<Violation> check(FoodLabel food) {
            /* --GAP--
              ** KOSHER and HALAL (declared for now)
                  *checking them needs certification data (we dont have it) need to look into
             */
            if (diet == DietType.KOSHER || diet == DietType.HALAL) {
                return Optional.empty();
            }
            for (Allergen allergen : allergens()) {
                if (food.declared().contains(allergen)) {
                    return found(food, Violation.Reason.DECLARED,
                            "label declares " + allergen.displayName());
                }
                Optional<String> word = allergen.findIn(food.ingredientText());
                if (word.isPresent()) {
                    return found(food, Violation.Reason.INGREDIENT,
                            "contains " + allergen.displayName() + " ('" + word.get() + "')");
                }
            }
            for (IngredientMatcher matcher : words()) {
                Optional<String> word = matcher.findIn(food.ingredientText());
                if (word.isPresent()) {
                    String what = matcher == MEAT ? "meat" : "an animal product";
                    return found(food, Violation.Reason.INGREDIENT,
                            "contains " + what + " ('" + word.get() + "')");
                }
            }
            if (tracesCount()) {
                for (Allergen allergen : allergens()) {
                    Optional<Violation> trace = mayContain(this, food, allergen);
                    if (trace.isPresent()) {
                        return trace;
                    }
                }
            }
            if (!food.hasIngredientList()) {
                return found(food, Violation.Reason.NO_INFO,
                        "no ingredient list, so it can't be confirmed " + describe());
            }
            return Optional.empty();
        }

        @Override
        public boolean isHard() {
            return true;
        }

        @Override
        public String describe() {
            return diet.name().toLowerCase().replace('_', ' ');
        }

        @Override
        public Kind kind() {
            return Kind.DIET;
        }

        @Override
        public String value() {
            return diet.name();
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof DietRestriction other && diet == other.diet;
        }

        @Override
        public int hashCode() {
            return Objects.hash("diet", diet);
        }
    }

    /* The "I don't like" classs:
        Soft: a recipe with <INGREDIENT> still shows up for a <INGREDIENT>hater
        it will be ranked lower
     */
    static final class DislikedIngredient extends Restriction {

        private final String ingredient;   // stored lower-case and trimmed

        private DislikedIngredient(String ingredient) {
            Objects.requireNonNull(ingredient, "ingredient");
            if (ingredient.isBlank()) {
                throw new IllegalArgumentException("ingredient is required");
            }
            this.ingredient = ingredient.strip().toLowerCase();
        }

        @Override
        public Optional<Violation> check(FoodLabel food) {
            if (IngredientMatcher.normalise(food.ingredientText())
                    .contains(IngredientMatcher.normalise(ingredient))) {
                return found(food, Violation.Reason.DISLIKED, "contains " + ingredient);
            }
            return Optional.empty();
        }

        @Override
        public boolean isHard() {
            return false;
        }

        @Override
        public String describe() {
            return "dislikes " + ingredient;
        }

        @Override
        public Kind kind() {
            return Kind.DISLIKE;
        }

        @Override
        public String value() {
            return ingredient;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof DislikedIngredient other && ingredient.equals(other.ingredient);
        }

        @Override
        public int hashCode() {
            return Objects.hash("dislike", ingredient);
        }
    }
}