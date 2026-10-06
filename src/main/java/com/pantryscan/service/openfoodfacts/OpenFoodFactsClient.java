package com.pantryscan.service.openfoodfacts;

import com.pantryscan.model.PantryItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/*
 Looks up a barcode on Open Food Facts and returns a PantryItem.

 @Service makes this a Spring bean: Boot creates one instance at startup and
 hands it to anything that asks for an OpenFoodFactsClient in its constructor.
 That one instance owns the cache, which is why the cache works across calls.
 */
@Service
public class OpenFoodFactsClient {

    // Only the fields the mapper reads. Asking for less = smaller, faster response.
    private static final String FIELDS =
            "product_name,ingredients_text,ingredients_text_en,allergens_tags,traces_tags,nutriments";

    private final RestClient restClient;

    // barcode → result. Optional.empty() is cached too: a barcode OFF doesn't
    // know won't be known five seconds later either, and re-asking wastes a call.
    private final Map<String, Optional<PantryItem>> cache = new ConcurrentHashMap<>();

    /*
     Boot auto-configures a RestClient.Builder bean; we take it, pin the base
     URL and User-Agent, and build our own client. The two @Value strings come
     from application.yml — tests override them to point at a fake server.
     */
    public OpenFoodFactsClient(RestClient.Builder builder,
                               @Value("${openfoodfacts.base-url}") String baseUrl,
                               @Value("${openfoodfacts.user-agent}") String userAgent) {
        this.restClient = builder
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.USER_AGENT, userAgent)
                .build();
    }

    /**
     * Returns the product for this barcode, or empty if OFF doesn't have it.
     * The first call for a barcode hits the network; later calls are answered
     * from the cache. A network/server error is NOT cached — it throws, and
     * the next call tries again.
     */
    public Optional<PantryItem> lookup(String barcode) {
        // computeIfAbsent: if the key is missing, call fetch() and store the
        // result; if present, return the stored value without calling fetch().
        return cache.computeIfAbsent(barcode, this::fetch);
    }

    private Optional<PantryItem> fetch(String barcode) {
        OpenFoodFactsResponse response;
        try {
            response = restClient.get()
                    // {barcode} is a URI template variable; RestClient fills
                    // it in and URL-encodes it, so we never build URLs by hand.
                    .uri("/api/v2/product/{barcode}?fields=" + FIELDS, barcode)
                    .retrieve()
                    .body(OpenFoodFactsResponse.class);
        } catch (HttpClientErrorException.NotFound e) {
            // OFF answers 404 for an unknown barcode. That's a normal "no",
            // not an error.
            return Optional.empty();
        }

        // Belt and braces: some OFF deployments return 200 with status 0.
        if (response == null || response.status() != 1 || response.product() == null) {
            return Optional.empty();
        }
        return Optional.of(OpenFoodFactsMapper.toPantryItem(barcode, response.product()));
    }
}