package com.pantryscan.service.openfoodfacts;

import com.pantryscan.model.PantryItem;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.annotation.DirtiesContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
/*
 @RestClientTest loads only what the client needs (RestClient.Builder,
 Jackson, our one bean) — no database, no Tomcat — and wires a
 MockRestServiceServer into the builder so every request is intercepted.
 */
@RestClientTest(OpenFoodFactsClient.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class OpenFoodFactsClientTest {

    @Autowired
    private OpenFoodFactsClient client;

    @Autowired
    private MockRestServiceServer server;

    private static final String NUTELLA_URL =
            "https://world.openfoodfacts.org/api/v2/product/3017620422003?fields="
            + "product_name,ingredients_text,ingredients_text_en,allergens_tags,traces_tags,nutriments";

    /** "We can look up a barcode and get product data back." */
    @Test
    void returnsMappedItemWhenFound() throws IOException {
        server.expect(requestTo(NUTELLA_URL))
                .andExpect(header("User-Agent", "PantryScan/0.1 (https://github.com/dabloopy/PantryScan)"))
                .andRespond(withSuccess(fixture("/openfoodfacts/nutella.json"), MediaType.APPLICATION_JSON));

        Optional<PantryItem> result = client.lookup("3017620422003");

        assertTrue(result.isPresent());
        assertEquals("Nutella", result.get().getName());
        server.verify();   // every expect() above was actually hit
    }

    /** OFF says 404 → empty, no exception. */
    @Test
    void returnsEmptyWhenNotFound() {
        server.expect(requestTo("https://world.openfoodfacts.org/api/v2/product/000?fields="
                        + "product_name,ingredients_text,ingredients_text_en,allergens_tags,traces_tags,nutriments"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertTrue(client.lookup("000").isEmpty());
        server.verify();
    }

    /** "Looking up the same barcode twice doesn't hit the API twice." */
    @Test
    void secondLookupIsServedFromCache() throws IOException {
        // once(): the mock will FAIL the test if this URL is requested twice.
        server.expect(once(), requestTo(NUTELLA_URL))
                .andRespond(withSuccess(fixture("/openfoodfacts/nutella.json"), MediaType.APPLICATION_JSON));

        client.lookup("3017620422003");
        client.lookup("3017620422003");

        server.verify();
    }

    private String fixture(String path) throws IOException {
        return new String(getClass().getResourceAsStream(path).readAllBytes(), StandardCharsets.UTF_8);
    }
}