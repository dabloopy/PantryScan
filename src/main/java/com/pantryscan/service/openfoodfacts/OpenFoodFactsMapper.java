package com.pantryscan.service.openfoodfacts;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Converts an OpenFoodFactsResponse.Product into a PantryItem.
 */
public final class OpenFoodFactsMapper {

    private OpenFoodFactsMapper() {}

    /**
     * Converts an OpenFoodFactsResponse.Product into a PantryItem.
     * The OFF response is dumb data, no logic. This class does the logic.
     * 
     * @param barcode The barcode of the product.
     * @param product The OpenFoodFactsResponse.Product to convert.
     * @return A PantryItem representing the product.
     */
    public static PantryItem toPantryItem(String barcode, OpenFoodFactsResponse.Product product) {
        return new PantryItem(name(product, barcode), 
            barcode, ingredients(product), 
            allergens(product.allergensTags()), allergens(product.tracesTags()),
            nutrition(product),
            // The user sets the real quantity when adding the item.
            1.0, "count"
        );
    }

    /**
     * Extracts the product name from the product.
     * Returns a default name if no product name is available.
     * 
     * @param product The OpenFoodFactsResponse.Product to extract the name from.
     * @param barcode The barcode of the product, used for the default name.
     * @return The product name, or a default name if not available.
     */
    private static String name(OpenFoodFactsResponse.Product product, String barcode) {
        String raw = product.productName();
        if (raw != null && !raw.isBlank()) {
            return raw.strip();
        }
        return "Unknown product " + barcode;
    }

    /**
     * Extracts the ingredients list from the product.
     * Returns an empty list if no ingredients are available.
     * 
     * @param product The OpenFoodFactsResponse.Product to extract the ingredients from.
     * @return A list of ingredients, or an empty list if not available.
     */
    private static List<String> ingredients(OpenFoodFactsResponse.Product product) {
        String text = firstNonBlank(product.ingredientsTextEn(), product.ingredientsText());
        if (text == null) {
            return List.of();
        }
        return Arrays.stream(text.split(","))
                .map(String::strip)
                .filter(s -> !s.isBlank())
                .toList();
    }

    /**
     * Returns the first non-blank string, or null if both are blank.
     * 
     * @param first The first string to check.
     * @param second The second string to check.
     * @return The first non-blank string, or null if both are blank.
     */
    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        if (second != null && !second.isBlank()) {
            return second;
        }
        return null;
    }

    /**
     * Maps Open Food Facts allergen tags to our Allergen enum.
     * <p>
     * Returns an empty set if no allergens are available.
     */
    private static final Map<String, Allergen> TAGS = Map.ofEntries(
            Map.entry("en:peanuts", Allergen.PEANUTS),
            Map.entry("en:nuts", Allergen.TREE_NUTS),
            Map.entry("en:milk", Allergen.MILK),
            Map.entry("en:eggs", Allergen.EGGS),
            Map.entry("en:fish", Allergen.FISH),
            Map.entry("en:crustaceans", Allergen.CRUSTACEANS),
            Map.entry("en:molluscs", Allergen.MOLLUSCS),
            Map.entry("en:soybeans", Allergen.SOY),
            Map.entry("en:gluten", Allergen.GLUTEN),
            Map.entry("en:sesame-seeds", Allergen.SESAME),
            Map.entry("en:mustard", Allergen.MUSTARD),
            Map.entry("en:celery", Allergen.CELERY),
            Map.entry("en:lupin", Allergen.LUPIN),
            Map.entry("en:sulphur-dioxide-and-sulphites", Allergen.SULPHITES));

    /**
     * Maps OFF allergen tags (allergens_tags or traces_tags) to our enum.
     * <p>
     * Returns an empty set if there are no tags. Unknown tags are skipped.
     * 
     * @param tags taxonomy ids like "en:milk", or null.
     * @return A set of allergens, or an empty set if not available.
     */
    private static Set<Allergen> allergens(List<String> tags) {
        if (tags == null) {
            return Set.of();
        }
        return tags.stream()
                .map(TAGS::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /**
     * Extracts the nutrition facts from the product.
     * <p>
     * Returns an empty set if no nutrition facts are available.
     * @param product The OpenFoodFactsResponse.Product to extract the nutrition facts from.
     * @return A set of nutrition facts, or an empty set if not available.
     */
    private static NutritionFacts nutrition(OpenFoodFactsResponse.Product product) {
        OpenFoodFactsResponse.Nutriments n = product.nutriments();
        if (n == null) {
            return NutritionFacts.empty();
        }
        Map<Nutrient, Double> values = new EnumMap<>(Nutrient.class);
        putIfPresent(values, Nutrient.ENERGY_KCAL, n.energyKcal());
        putIfPresent(values, Nutrient.ENERGY_KJ, n.energyKj());
        putIfPresent(values, Nutrient.FAT, n.fat());
        putIfPresent(values, Nutrient.SATURATED_FAT, n.saturatedFat());
        putIfPresent(values, Nutrient.CARBOHYDRATES, n.carbohydrates());
        putIfPresent(values, Nutrient.SUGARS, n.sugars());
        putIfPresent(values, Nutrient.FIBER, n.fiber());
        putIfPresent(values, Nutrient.PROTEIN, n.proteins());
        putIfPresent(values, Nutrient.SALT, n.salt());
        putIfPresent(values, Nutrient.SODIUM, n.sodium());
        putIfPresent(values, Nutrient.FRUIT_VEG_NUTS_PERCENT, n.fruitVegNutsPercent());
        return new NutritionFacts(values);
    }

    /**
     * Puts a nutrient value into the map if it is not null.
     * 
     * @param values The map to put the nutrient value into.
     * @param nutrient The nutrient to put into the map.
     * @param value The value of the nutrient to put into the map.
     *
     */
    private static void putIfPresent(Map<Nutrient, Double> values, Nutrient nutrient, Double value) {
        if (value != null) {
            values.put(nutrient, value);
        }
    }
}