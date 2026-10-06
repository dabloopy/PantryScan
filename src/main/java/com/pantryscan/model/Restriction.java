package com.pantryscan.model;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/*
 Rule a user has about food and how to check an item against it
 - constraint engine loop over a Set<Restriction> without knowing which kinds are in it
 - subclasses nested so nothing outside this file needs to name them
    **I might change later since i see an issue in finding a broken spot or adding allergies/diets**
            **just like KOSHER and HALAL**
 */
public abstract sealed class Restriction
        permits Restriction.AllergenRestriction,
        Restriction.DietRestriction,
        Restriction.DislikedIngredient {

    // --- the contract every restriction fulfils ---

    //does  item break the rule?
    public abstract boolean isViolatedBy(PantryItem item);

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

        @Override
        public boolean isViolatedBy(PantryItem item) {
            return item.contains(allergen);
        }

        @Override
        public boolean isHard() {
            return true;
        }

        @Override
        public String describe() {
            return "allergic to " + allergen.name().toLowerCase().replace('_', ' ');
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

        private static final List<String> MEAT = List.of(
                "beef", "pork", "chicken", "turkey", "lamb", "veal", "bacon",
                "ham", "sausage", "gelatin", "lard", "duck", "venison");

        private static final List<String> FISH_AND_SEAFOOD = List.of(
                "fish", "salmon", "tuna", "cod", "anchovy", "shrimp", "prawn",
                "crab", "lobster", "clam", "mussel", "oyster", "squid");

        private final DietType diet;

        private DietRestriction(DietType diet) {
            this.diet = Objects.requireNonNull(diet, "diet");
        }

        @Override
        public boolean isViolatedBy(PantryItem item) {
            return switch (diet) {
                case VEGAN -> containsAny(item, EnumSet.of(
                        Allergen.MILK, Allergen.EGGS, Allergen.FISH,
                        Allergen.CRUSTACEANS, Allergen.MOLLUSCS))
                        || hasAny(item, MEAT) || hasAny(item, FISH_AND_SEAFOOD);
                case VEGETARIAN -> containsAny(item, EnumSet.of(
                        Allergen.FISH, Allergen.CRUSTACEANS, Allergen.MOLLUSCS))
                        || hasAny(item, MEAT) || hasAny(item, FISH_AND_SEAFOOD);
                case PESCATARIAN -> hasAny(item, MEAT);
                case GLUTEN_FREE -> item.contains(Allergen.GLUTEN);
                case DAIRY_FREE -> item.contains(Allergen.MILK);
                case NUT_FREE -> item.contains(Allergen.PEANUTS) || item.contains(Allergen.TREE_NUTS);
                /* --GAP--
                  ** KOSHER and HALAL (declared for now)
                      *checking them needs certification data (we dont have it) need to look into
                 */
                case KOSHER, HALAL -> false;
            };
        }

        private static boolean containsAny(PantryItem item, Set<Allergen> allergens) {
            for (Allergen allergen : allergens) {
                if (item.contains(allergen)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean hasAny(PantryItem item, List<String> words) {
            for (String word : words) {
                if (item.hasIngredient(word)) {
                    return true;
                }
            }
            return false;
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
        public boolean isViolatedBy(PantryItem item) {
            return item.hasIngredient(ingredient);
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