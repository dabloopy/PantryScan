package com.pantryscan.service.openfoodfacts;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OpenFoodFactsResponseTest {
    
    /**
     * Tests that a valid JSON response is deserialized correctly.
     */
    @Test
    void testDeserialize() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        OpenFoodFactsResponse response = mapper.readValue(
                getClass().getResourceAsStream("/openfoodfacts/nutella.json"),
                OpenFoodFactsResponse.class);

        assertEquals(1, response.status());

        OpenFoodFactsResponse.Product product = response.product();
        assertEquals("Nutella", product.productName());
        assertEquals(List.of("en:milk", "en:nuts", "en:soybeans"), product.allergensTags());

        OpenFoodFactsResponse.Nutriments n = product.nutriments();
        assertEquals(6.3, n.proteins());
        assertEquals(13.0, n.fruitVegNutsPercent());
        assertEquals(539.0, n.energyKcal());
    }

    /**
     * Tests that a missing product field results in a null product.
     */
    @Test
    void missingProductIsNull() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        OpenFoodFactsResponse response = mapper.readValue(
                "{\"status\":0,\"status_verbose\":\"product not found\"}",
                OpenFoodFactsResponse.class);

        assertEquals(0, response.status());
        assertNull(response.product());
    }
}