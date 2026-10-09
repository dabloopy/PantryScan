package com.pantryscan.model;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/*
Class for a food in the user's pantry (what it is, what's in it, and how much is left)

  Identity data (name, barcode, ingredients, allergens, nutrition)
    - describes the product

  A caller holding a reference can't alter this item's contents:
    - ingredient list and allergen (copied on the way in and out)

  Two ways to make one:
    - PantryItem.builder("Rice").ingredients("Rice").quantity(1, "kg").build()
        named steps, optional fields can be skipped (preferred)
    - new PantryItem(name, barcode, ingredients, allergens, nutrition, quantity, unit)
        all seven at once (the repository uses this when loading a row)
  Both end in the same constructor, so the same validation always runs.
 */
public class PantryItem {

    // Database key. Null until saved; assigned once by the repository.
    private Long id;

    private final String name;
    // null when entered manually
    private final String barcode;
    // as listed on the label, in order
    private final List<String> ingredients;
    // the label text, normalised once (IngredientText), for searching. Not stored.
    private final String ingredientText;
    private final Set<Allergen> declaredAllergens;
    // "may contain" allergens (Open Food Facts traces_tags). Not in the DB yet.
    private final Set<Allergen> declaredTraces;
    private final NutritionFacts nutrition;

    private double quantity;
    // "g", "ml", "count"
    private final String unit;

    //(name, barcode, ingredients, allergens, nutrition) -- no trace info
    public PantryItem(String name, String barcode, List<String> ingredients, Set<Allergen> declaredAllergens,
                      NutritionFacts nutrition, double quantity, String unit) {
        this(name, barcode, ingredients, declaredAllergens, Set.of(), nutrition, quantity, unit);
    }

    public PantryItem(String name, String barcode, List<String> ingredients, Set<Allergen> declaredAllergens,
                      Set<Allergen> declaredTraces, NutritionFacts nutrition, double quantity, String unit) {

        this.name = requireText(name, "name");
        this.barcode = barcode;
        // immutable copy
        this.ingredients = List.copyOf(ingredients);
        this.ingredientText = IngredientText.normalise(String.join(", ", this.ingredients));

        // our own set
        this.declaredAllergens = declaredAllergens.isEmpty()
                ? EnumSet.noneOf(Allergen.class) : EnumSet.copyOf(declaredAllergens);
        this.declaredTraces = declaredTraces.isEmpty()
                ? EnumSet.noneOf(Allergen.class) : EnumSet.copyOf(declaredTraces);
        this.nutrition = Objects.requireNonNull(nutrition, "nutrition");
        this.unit = requireText(unit, "unit");
        // reuse the validation
        setQuantity(quantity);
    }


    public static Builder builder(String name) {
        return new Builder(name);
    }

    /*
     Called by the repository after INSERT (or when loading a row).
     Guarded so an id can't be swapped out from under a saved item.
     */
    public void assignId(long id) {
        if (this.id != null && this.id != id) {
            throw new IllegalStateException("item already has id " + this.id);
        }
        this.id = id;
    }

    // label declares allergen? or any of its keywords appear in ingredient list?
    public boolean contains(Allergen allergen) {
        return declaredAllergens.contains(allergen) || allergen.appearsIn(ingredientText);
    }

    // is this word anywhere in the ingredient list?
    public boolean hasIngredient(String ingredient) {
        return ingredientText.contains(IngredientText.normalise(ingredient));
    }

    public void setQuantity(double quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("quantity cannot be negative: " + quantity);
        }
        this.quantity = quantity;
    }

    // remove amount of ingreadient, but never goes below zero
    public void consume(double amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("amount cannot be negative: " + amount);
        }
        this.quantity = Math.max(0, this.quantity - amount);
    }
    //check for empty
    public boolean isEmpty() {
        return quantity == 0;
    }

    // accessors: Set them to strings or copies so no manipulaiton could happen
    //null means "not saved yet"
    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getBarcode() {
        return barcode;
    }

    public List<String> getIngredients() {
        return List.copyOf(ingredients);
    }

    public Set<Allergen> getDeclaredAllergens() {
        return Set.copyOf(declaredAllergens);
    }

    public Set<Allergen> getDeclaredTraces() {
        return Set.copyOf(declaredTraces);
    }

    public NutritionFacts getNutrition() {
        //safe to share because its enum
        return nutrition;
    }

    public double getQuantity() {
        return quantity;
    }

    public String getUnit() {
        return unit;
    }

    @Override
    public String toString() {
        return name + " (" + quantity + " " + unit + ")";
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.strip();
    }

    /*
     Builder: collects fields one at a time, then build() hands them all to
     the constructor. Handy when data arrives in pieces (a barcode scan may
     come back with ingredients but no nutrition, or vice versa).

       name     -> required (passed to builder())
       quantity -> required, along with its unit (quantity(400, "g"))
       barcode, ingredients, allergens, traces, nutrition -> optional;
                   default to null / empty / empty / empty / NutritionFacts.empty()

     Nothing is checked until build(), so a half-filled builder is fine to
     pass around. build() throws IllegalArgumentException exactly as the
     constructor would (blank name, missing unit, negative quantity).
     */
    public static final class Builder {

        private final String name;
        private String barcode;
        private List<String> ingredients = List.of();
        private Set<Allergen> allergens = Set.of();
        private Set<Allergen> traces = Set.of();
        private NutritionFacts nutrition = NutritionFacts.empty();
        private double quantity;
        private String unit;

        private Builder(String name) {
            this.name = name;
        }

        public Builder barcode(String barcode) {
            this.barcode = barcode;
            return this;
        }

        public Builder ingredients(String... ingredients) {
            return ingredients(Arrays.asList(ingredients));
        }

        public Builder ingredients(List<String> ingredients) {
            this.ingredients = List.copyOf(ingredients);
            return this;
        }

        public Builder allergens(Allergen... allergens) {
            return allergens(Set.of(allergens));
        }

        public Builder allergens(Set<Allergen> allergens) {
            this.allergens = Set.copyOf(allergens);
            return this;
        }

        // "may contain" allergens
        public Builder traces(Allergen... traces) {
            return traces(Set.of(traces));
        }

        public Builder traces(Set<Allergen> traces) {
            this.traces = Set.copyOf(traces);
            return this;
        }

        public Builder nutrition(NutritionFacts nutrition) {
            this.nutrition = nutrition;
            return this;
        }

        // amount and unit together, so you can't set one and forget the other
        public Builder quantity(double quantity, String unit) {
            this.quantity = quantity;
            this.unit = unit;
            return this;
        }

        public PantryItem build() {
            return new PantryItem(name, barcode, ingredients, allergens, traces, nutrition, quantity, unit);
        }
    }
}