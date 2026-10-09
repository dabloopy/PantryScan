package com.pantryscan.service.openfoodfacts;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Allergen;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.PantryItem;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OpenFoodFactsMapperTest {

    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * "The response is turned into a PantryItem." Real OFF data in, our
     * domain object out, with every field landing where it should.
     */
    @Test
    void mapsRealProduct() throws IOException {
        OpenFoodFactsResponse response = mapper.readValue(
                getClass().getResourceAsStream("/openfoodfacts/nutella.json"),
                OpenFoodFactsResponse.class);

        PantryItem item = OpenFoodFactsMapper.toPantryItem("3017620422003", response.product());

        assertEquals("Nutella", item.getName());
        assertEquals("3017620422003", item.getBarcode());
        // en:milk → MILK, en:nuts → TREE_NUTS, en:soybeans → SOY
        assertEquals(Set.of(Allergen.MILK, Allergen.TREE_NUTS, Allergen.SOY), item.getDeclaredAllergens());
        assertEquals(6.3, item.getNutrition().get(Nutrient.PROTEIN).orElseThrow());
        assertFalse(item.getIngredients().isEmpty());
        // contains() checks the declared set OR the ingredient text
        assertTrue(item.contains(Allergen.MILK));
        assertFalse(item.contains(Allergen.PEANUTS));
        assertEquals(1.0, item.getQuantity());
        assertEquals("count", item.getUnit());
    }

    /**
     * "Missing data doesn't crash anything." A product record with nothing
     * in it still maps — to an item that is honest about knowing nothing.
     */
    @Test
    void mapsProductWithNoData() {
        OpenFoodFactsResponse.Product empty =
                new OpenFoodFactsResponse.Product(null, null, null, null, null, null);

        PantryItem item = OpenFoodFactsMapper.toPantryItem("000", empty);

        assertEquals("Unknown product 000", item.getName());
        assertTrue(item.getIngredients().isEmpty());        // unknown, not "none"
        assertTrue(item.getDeclaredAllergens().isEmpty());
        assertFalse(item.getNutrition().has(Nutrient.FAT)); // absent, not 0
    }

    /**
     * OFF has hundreds of allergen tags beyond the 14 we model. Unknown ones
     * are skipped, known ones still land.
     */
    @Test
    void ignoresUnknownAllergenTags() {
        OpenFoodFactsResponse.Product product = new OpenFoodFactsResponse.Product(
                "Mystery Bar", null, "sugar, milk", List.of("en:kryptonite", "en:milk"), null, null);

        PantryItem item = OpenFoodFactsMapper.toPantryItem("111", product);

        assertEquals(Set.of(Allergen.MILK), item.getDeclaredAllergens());
        assertEquals(List.of("sugar", "milk"), item.getIngredients());
    }

    /**
     * traces_tags ("may contain") land in their own set, separate from
     * allergens the product actually contains.
     */
    @Test
    void mapsTracesSeparatelyFromAllergens() throws IOException {
        OpenFoodFactsResponse response = mapper.readValue(
                getClass().getResourceAsStream("/openfoodfacts/may-contain.json"),
                OpenFoodFactsResponse.class);

        PantryItem item = OpenFoodFactsMapper.toPantryItem("17", response.product());

        assertTrue(item.getDeclaredAllergens().isEmpty());
        assertEquals(Set.of(Allergen.PEANUTS, Allergen.TREE_NUTS), item.getDeclaredTraces());
    }
}
