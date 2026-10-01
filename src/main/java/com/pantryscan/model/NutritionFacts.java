package com.pantryscan.model;

import java.util.Map;
import java.util.Optional;

/*
 Per-100 g nutrient values for one food.
 A record: immutable, with equals, hashCode, toString
*/
public record NutritionFacts(Map<Nutrient, Double> values) {
    /*
        Constructor runs before the field is assigned,
        so it can validate or normalise the argument
     */
    public NutritionFacts {
        //Map.copyOf() makes an immutable copy (caller can't change our data)
        values = Map.copyOf(values);
    }

    // item we know nothing about nutritionally
    public static NutritionFacts empty() {
        return new NutritionFacts(Map.of());
    }

    // value if we have it, empty if unknown
    public Optional<Double> get(Nutrient nutrient) {
        return Optional.ofNullable(values.get(nutrient));
    }

    public boolean has(Nutrient nutrient) {
        return values.containsKey(nutrient);
    }

    /*
        True when every nutrient in the list is present
        Nutri-Score -> can't be computed if any of its inputs is missing
     */
    public boolean hasAll(Nutrient... nutrients) {
        for (Nutrient nutrient : nutrients) {
            if (!values.containsKey(nutrient)) {
                return false;
            }
        }
        return true;
    }
}
