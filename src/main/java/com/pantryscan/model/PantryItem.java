package com.pantryscan.model;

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
 */
public class PantryItem {

    private final String name;
    // null when entered manually
    private final String barcode;
    // as listed on the label, in order
    private final List<String> ingredients;
    // the raw label text, for allergen keyword search
    private final String ingredientText;
    private final Set<Allergen> declaredAllergens;
    private final NutritionFacts nutrition;

    private double quantity;
    // "g", "ml", "count"
    private final String unit;

    //(name, barcode, ingredients, allergens, nutrition)
    public PantryItem(String name, String barcode, List<String> ingredients, Set<Allergen> declaredAllergens,
                      NutritionFacts nutrition, double quantity, String unit) {

        this.name = requireText(name, "name");
        this.barcode = barcode;
        // immutable copy
        this.ingredients = List.copyOf(ingredients);
        this.ingredientText = String.join(", ", this.ingredients).toLowerCase();

        // our own set
        this.declaredAllergens = declaredAllergens.isEmpty()
                ? EnumSet.noneOf(Allergen.class) : EnumSet.copyOf(declaredAllergens);
        this.nutrition = Objects.requireNonNull(nutrition, "nutrition");
        this.unit = requireText(unit, "unit");
        // reuse the validation
        setQuantity(quantity);
    }


    // label declares allergen? or any of its keywords appear in ingredient list?
    public boolean contains(Allergen allergen) {
        return declaredAllergens.contains(allergen) || allergen.appearsIn(ingredientText);
    }

    // is this word anywhere in the ingredient list?
    public boolean hasIngredient(String ingredient) {
        return ingredientText.contains(ingredient.strip().toLowerCase());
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
}