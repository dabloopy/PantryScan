package com.pantryscan.service.spoonacular;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.RecipeDetails;
import com.pantryscan.model.RecipeSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/*
 Offline SpoonacularClient: serves responses recorded from the live API
 (scripts/capture-fixtures.sh) from the classpath. No key, no network.
 Used when spoonacular.mode=fixtures, which is the default, so a fresh clone
 and the demo work without a key.

 It extends SpoonacularClient instead of sharing an interface so that
 RecipeSearchService and the controllers stay untouched. SpoonacularFixturesConfig
 registers it as @Primary, so Spring injects this one wherever a
 SpoonacularClient is asked for. The live bean still exists but is never called.

 Deliberately NOT a scanned @Service: @RestClientTest(SpoonacularClient.class)
 pulls in subclasses of the class under test, and a second RestClient in that
 test breaks its MockRestServiceServer. Slice tests skip @Configuration classes,
 so registering it there keeps it out of them.

 Like RecordedAgentClient, the search ignores its query: search.json was
 captured with the demo pantry and profile, so for the scripted demo it IS the
 right answer. Recipe details come from recipe-{id}.json. An id with no file
 is treated like a live 404: empty, not an error.
 */
public class FixtureSpoonacularClient extends SpoonacularClient {

    private static final Logger log = LoggerFactory.getLogger(FixtureSpoonacularClient.class);

    static final String SEARCH_FILE = "search.json";

    private final ObjectMapper json;
    private final String dir;
    private final SpoonacularSearchResponse search;

    /** @param dir classpath folder holding search.json and recipe-{id}.json */
    public FixtureSpoonacularClient(ObjectMapper json, String dir) {
        // The parent needs a RestClient to construct; every HTTP method is
        // overridden, so it gets a private one that is never used (not Boot's
        // shared builder, which test slices customise).
        super(RestClient.builder(), "http://unused.invalid", "");
        this.json = json;
        this.dir = dir;
        // Load the search once, now. Fail at startup, not on the first click,
        // if the fixtures are missing — the demo should die early.
        this.search = read(SEARCH_FILE, SpoonacularSearchResponse.class)
                .orElseThrow(() -> new SpoonacularException(
                        "no Spoonacular fixtures at classpath:" + dir + "/" + SEARCH_FILE
                                + " (run scripts/capture-fixtures.sh, or set SPOONACULAR_MODE=live)"));
        log.info("Spoonacular mode: fixtures ({} recipes from classpath:{})",
                search.results() == null ? 0 : search.results().size(), dir);
    }

    @Override
    public List<RecipeSummary> searchByIngredients(List<String> ingredients, SpoonacularFilters filters) {
        log.debug("fixtures mode: ignoring search for {} with {}", ingredients, filters);
        return SpoonacularMapper.toSummaries(search);
    }

    @Override
    public Optional<RecipeDetails> getRecipe(long id) {
        return read("recipe-" + id + ".json", SpoonacularRecipeResponse.class)
                .map(SpoonacularMapper::toDetails);
    }

    @Override
    public Map<Long, RecipeDetails> getRecipes(List<Long> ids) {
        Map<Long, RecipeDetails> out = new LinkedHashMap<>();
        if (ids == null) {
            return out;
        }
        for (Long id : ids) {
            getRecipe(id).ifPresent(details -> out.put(id, details));
        }
        return out;
    }

    // One fixture file parsed as `type`, or empty if there's no such file.
    // A file that exists but won't parse is a broken fixture: fail loudly.
    private <T> Optional<T> read(String file, Class<T> type) {
        String path = dir + "/" + file;
        try (InputStream in = FixtureSpoonacularClient.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(json.readValue(in, type));
        } catch (IOException e) {
            throw new SpoonacularException("could not read Spoonacular fixture " + path, e);
        }
    }
}
