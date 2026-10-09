package com.pantryscan.service.openfoodfacts;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Open Food Facts product response:
 * Mirror of the Open Food Facts v2 product response. Dumb data, no logic:
 * Jackson fills it in, OpenFoodFactsProductMapper turns it into a PantryItem.
 * 
 * Records work as Jackson targets out of the box in Spring Boot 3: 
 * the record components are the JSON fields. @JsonProperty is only needed where
 * the JSON name isn't a legal Java identifier (hyphens) or differs from ours.
 * 
 * ignoreUnknown = true on every level:
 * OFF returns dozens of fields we don't ask for (and adds new ones without notice). 
 * Without it, one unexpected key fails the whole parse.
 * <p>
 * See https://world.openfoodfacts.org/data for the JSON schema.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenFoodFactsResponse(
        // 1 = found, 0 = not found. On a miss, "product" is absent (null).
        int status,
        Product product
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Product(
            @JsonProperty("product_name") String productName,
            // Primary-language text; may be French, German, etc.
            @JsonProperty("ingredients_text") String ingredientsText,
            // English text when OFF has it. Prefer this for keyword matching.
            @JsonProperty("ingredients_text_en") String ingredientsTextEn,
            // Taxonomy ids like "en:milk", "en:nuts". Language-neutral.
            @JsonProperty("allergens_tags") List<String> allergensTags,
            // Same taxonomy ids, for "may contain traces of ...".
            @JsonProperty("traces_tags") List<String> tracesTags,
            Nutriments nutriments
    ) {}

    /**
     * Nutrient information for the product:
     * Only the per-100g keys we care about. 
     * Everything is Double (object reference type) missing key stays null 
     * instead of (0.0). Lets NutritionFacts report "unknown".
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Nutriments(
            @JsonProperty("energy-kcal_100g") Double energyKcal,
            @JsonProperty("energy-kj_100g") Double energyKj,
            @JsonProperty("fat_100g") Double fat,
            @JsonProperty("saturated-fat_100g") Double saturatedFat,
            @JsonProperty("carbohydrates_100g") Double carbohydrates,
            @JsonProperty("sugars_100g") Double sugars,
            @JsonProperty("fiber_100g") Double fiber,
            @JsonProperty("proteins_100g") Double proteins,
            @JsonProperty("salt_100g") Double salt,
            @JsonProperty("sodium_100g") Double sodium,
            @JsonProperty("fruits-vegetables-nuts-estimate-from-ingredients_100g") Double fruitVegNutsPercent
    ) {}
}