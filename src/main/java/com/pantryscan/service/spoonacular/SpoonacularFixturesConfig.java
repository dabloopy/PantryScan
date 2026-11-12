package com.pantryscan.service.spoonacular;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Registers the offline FixtureSpoonacularClient when spoonacular.mode=fixtures
 * (the default). @Primary means every SpoonacularClient injection point gets
 * it instead of the live client, without changing any of them.
 * <p>
 * A @Configuration rather than @Service on the class itself so slice tests
 * like @RestClientTest(SpoonacularClient.class) never load it; see the
 * comment on FixtureSpoonacularClient. Same idea as AgentConfig.
 */
@Configuration
public class SpoonacularFixturesConfig {

    @Bean
    @Primary
    @ConditionalOnProperty(name = "spoonacular.mode", havingValue = "fixtures")
    public FixtureSpoonacularClient fixtureSpoonacularClient(
            ObjectMapper json,
            @Value("${spoonacular.fixtures-dir:spoonacular-fixtures}") String dir) {
        return new FixtureSpoonacularClient(json, dir);
    }
}
