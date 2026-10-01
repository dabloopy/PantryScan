package com.pantryscan.model;

/*
    Dietary patterns a user can declare.
    These are hard constraints:
        if a recipe or item that violates one is excluded before the AI ever sees it.
 */
public enum DietType {
    VEGETARIAN("No meat, poultry, or fish"),
    VEGAN("No animal products at all"),
    PESCATARIAN("Vegetarian plus fish and seafood"),
    GLUTEN_FREE("No wheat, barley, rye, or other gluten sources"),
    DAIRY_FREE("No milk or milk-derived ingredients"),
    NUT_FREE("No peanuts or tree nuts"),
    KOSHER("Follows kosher dietary law"),
    HALAL("Follows halal dietary law");

    private final String description;

    DietType(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}