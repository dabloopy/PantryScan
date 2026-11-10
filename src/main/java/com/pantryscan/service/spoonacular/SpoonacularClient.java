package com.pantryscan.service.spoonacular;

import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/*
 Searches Spoonacular for recipes and fetches a recipe's details.

 Same shape as OpenFoodFactsClient: one @Service bean, built from Boot's
 RestClient.Builder, configured from application.yml (tests point it at a
 MockRestServiceServer).

 The API key goes in the x-api-key header rather than the URL, so it never
 shows up in logged URLs. A blank key doesn't stop the app starting; calls
 fail with a clear SpoonacularException until SPOONACULAR_API_KEY is set.
 */
@Service
public class SpoonacularClient {

    // Results per search. Each result costs part of a quota point, so keep it small.
    static final int RESULTS = 10;

    private final RestClient restClient;
    private final String apiKey;

    public SpoonacularClient(RestClient.Builder builder,
                             @Value("${spoonacular.base-url}") String baseUrl,
                             @Value("${spoonacular.api-key:}") String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.restClient = builder
                .baseUrl(baseUrl)
                .defaultHeader("x-api-key", this.apiKey)
                .build();
    }

    /**
     * Recipes that use these ingredients, fewest missing ingredients first,
     * with the profile's hard restrictions already filtered out by Spoonacular.
     */
    public List<RecipeSummary> searchByIngredients(List<String> ingredients, SpoonacularFilters filters) {
        SpoonacularSearchResponse response = call(() -> restClient.get()
                .uri(uri -> uri.path("/recipes/complexSearch")
                        .queryParam("includeIngredients", String.join(",", ingredients))
                        // adds usedIngredients / missedIngredients to each result
                        .queryParam("fillIngredients", true)
                        // adds readyInMinutes
                        .queryParam("addRecipeInformation", true)
                        .queryParam("sort", "min-missing-ingredients")
                        .queryParam("number", RESULTS)
                        .queryParamIfPresent("intolerances", joined(filters.intolerances()))
                        .queryParamIfPresent("diet", joined(filters.diets()))
                        .queryParamIfPresent("excludeIngredients", joined(filters.excludeIngredients()))
                        .build())
                .retrieve()
                .body(SpoonacularSearchResponse.class));
        return SpoonacularMapper.toSummaries(response);
    }

    /** The full recipe, or empty if Spoonacular has no recipe with this id. */
    public Optional<RecipeDetails> getRecipe(long id) {
        return call(() -> {
            try {
                SpoonacularRecipeResponse response = restClient.get()
                        .uri("/recipes/{id}/information?includeNutrition=false", id)
                        .retrieve()
                        .body(SpoonacularRecipeResponse.class);
                return Optional.ofNullable(response).map(SpoonacularMapper::toDetails);
            } catch (HttpClientErrorException.NotFound e) {
                // unknown id is a normal "no", not an outage
                return Optional.empty();
            }
        });
    }

    /**
     * Full recipes for several ids in ONE request (informationBulk), keyed by
     * id. Ids Spoonacular doesn't know are simply absent from the map. No ids,
     * no request.
     * See https://spoonacular.com/food-api/docs#Get-Recipe-Information-Bulk
     */
    public Map<Long, RecipeDetails> getRecipes(List<Long> ids) {
        Map<Long, RecipeDetails> out = new LinkedHashMap<>();
        if (ids == null || ids.isEmpty()) {
            return out;
        }
        String joinedIds = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        SpoonacularRecipeResponse[] response = call(() -> restClient.get()
                .uri(uri -> uri.path("/recipes/informationBulk")
                        .queryParam("ids", joinedIds)
                        .queryParam("includeNutrition", false)
                        .build())
                .retrieve()
                .body(SpoonacularRecipeResponse[].class));
        if (response != null) {
            for (SpoonacularRecipeResponse r : response) {
                if (r != null) {
                    out.put(r.id(), SpoonacularMapper.toDetails(r));
                }
            }
        }
        return out;
    }

    // Runs one request and turns every way it can fail into a SpoonacularException.
    private <T> T call(Supplier<T> request) {
        if (apiKey.isBlank()) {
            throw new SpoonacularException("no Spoonacular API key: set SPOONACULAR_API_KEY in .env");
        }
        try {
            return request.get();
        } catch (HttpClientErrorException e) {
            throw switch (e.getStatusCode().value()) {
                case 401 -> new SpoonacularException("Spoonacular rejected the API key", e);
                case 402 -> new SpoonacularException("Spoonacular's daily quota is used up", e);
                default -> new SpoonacularException("Spoonacular request failed: " + e.getStatusCode(), e);
            };
        } catch (RestClientException e) {
            // 5xx, timeouts, connection refused, unparseable JSON
            throw new SpoonacularException("could not reach Spoonacular", e);
        }
    }

    // comma-joined, or empty so the parameter is left off entirely
    private static Optional<String> joined(List<String> values) {
        return values.isEmpty() ? Optional.empty() : Optional.of(String.join(",", values));
    }
}