package com.pantryscan.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Allergen;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RecipeAgentTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static UserProfile milkAllergicProfile() {
        UserProfile p = new UserProfile("Demo");
        p.add(Restriction.allergy(Allergen.MILK));
        p.add(Restriction.dislike("cilantro"));
        return p;
    }

    private static List<PantryItem> pantry() {
        return List.of(
                new PantryItem("Eggs", null, List.of("Eggs"), Set.of(Allergen.EGGS), NutritionFacts.empty(), 12, "count"),
                new PantryItem("Olive oil", null, List.of("Olive oil"), Set.of(), NutritionFacts.empty(), 500, "ml"));
    }

    private static RecipeSummary recipe(long id, String title, List<String> has, List<String> missing) {
        return new RecipeSummary(id, title, null, 20, has, missing, List.of(), List.of());
    }

    @Test
    void userPromptCarriesRulesPantryAndCandidateIds() {
        RecipeAgent agent = new RecipeAgent((s, u) -> "", JSON);

        String prompt = agent.buildUserPrompt(milkAllergicProfile(), pantry(),
                List.of(recipe(101, "Omelette", List.of("eggs"), List.of("butter"))));

        assertTrue(prompt.contains("allergic to milk"));
        assertTrue(prompt.contains("dislikes cilantro"));
        assertTrue(prompt.contains("\"Eggs\""));
        assertTrue(prompt.contains("\"id\":101"));
        assertTrue(prompt.contains("\"missing\":[\"butter\"]"));
    }

    @Test
    void systemPromptDemandsJsonAndForbidsInventedRecipes() {
        assertTrue(RecipeAgent.SYSTEM_PROMPT.contains("JSON only"));
        assertTrue(RecipeAgent.SYSTEM_PROMPT.contains("Never invent recipes"));
    }
}