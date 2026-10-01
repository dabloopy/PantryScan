package com.pantryscan.model;

/*
 Nutrients we track - each with its value is expressed in.
 Values are per 100g of food, which is how Open Food Facts reports them
 */
public enum Nutrient {
    // Energy is reported both ways by Open Food Facts
    ENERGY_KCAL("kcal"),
    ENERGY_KJ("kJ"),

    // Macronutrients in grams
    FAT("g"),
    SATURATED_FAT("g"),
    CARBOHYDRATES("g"),
    SUGARS("g"),
    FIBER("g"),
    PROTEIN("g"),

    // Open Food Facts gives salt in g and sodium in g
    // -- we store whichever the source provides--
    SALT("g"),
    SODIUM("g"),

    // Nutri-Score's "positive" component: fruit, vegetables, legumes, nuts, as
    // a percentage of the product by weight.
    FRUIT_VEG_NUTS_PERCENT("%");

    private final String unit;

    Nutrient(String unit) {
        this.unit = unit;
    }

    public String unit() {
        return unit;
    }
}