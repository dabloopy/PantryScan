package com.pantryscan.service.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The agent. Given a profile, the pantry, and recipes that have ALREADY
 * passed SafetyChecker, asks the model to rank them, explain each pick, and
 * suggest pantry-based substitutions for missing ingredients — then checks
 * the model's answer against the same hard rules before returning it.
 *
 * Division of labour, which is the point of the design:
 *   deterministic code decides what is SAFE (SafetyChecker, before and after)
 *   the model decides what is GOOD (ranking, reasons, substitutions)
 * The model never sees a recipe that failed, and nothing it returns is shown
 * without being re-checked.
 */
@Service
public class RecipeAgent {

    private final AgentClient client;
    private final ObjectMapper json;

    public RecipeAgent(AgentClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    // ---- prompt ---------------------------------------------------------

    static final String SYSTEM_PROMPT = """
            You are the recipe assistant inside PantryScan. You receive a user's
            dietary profile, the contents of their pantry, and a list of candidate
            recipes that have already been checked as safe for them.

            Your job:
            1. Rank the candidates from best to worst fit for this user and pantry.
            2. Give a one-sentence reason for each.
            3. For each missing ingredient, suggest a substitute that IS in the
               pantry, with a short note. If nothing in the pantry works, omit it.

            Rules you must follow:
            - Only use recipe ids from the candidate list. Never invent recipes.
            - Never suggest a substitute that conflicts with the user's allergies
               or diets.
            - Respond with JSON only, no prose, no code fences, exactly this shape:
              {"suggestions":[{"recipeId":123,"reason":"...",
                "substitutions":[{"missing":"...","useInstead":"...","note":"..."}]}]}
            """;

    /**
     * The user turn: profile rules, pantry contents, and the candidates as
     * compact JSON. Built with Jackson rather than string concatenation so a
     * quote in a recipe title can't break the prompt.
     */
    String buildUserPrompt(UserProfile profile, List<PantryItem> pantry, List<RecipeSummary> candidates) {
        List<String> hard = new ArrayList<>();
        for (Restriction r : profile.getHardRestrictions()) {
            hard.add(r.describe());
        }
        List<String> soft = new ArrayList<>();
        for (Restriction r : profile.getSoftRestrictions()) {
            soft.add(r.describe());
        }
        List<String> pantryNames = new ArrayList<>();
        for (PantryItem item : pantry) {
            pantryNames.add(item.getName());
        }

        // Only what the model needs per recipe: id to refer back to, title,
        // what the pantry covers, what it doesn't. Not the full ingredient
        // lines — keeps the prompt small and the quota bill smaller.
        List<Map<String, Object>> recipes = new ArrayList<>();
        for (RecipeSummary c : candidates) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", c.id());
            r.put("title", c.title());
            r.put("has", c.usedIngredients());
            r.put("missing", c.missedIngredients());
            recipes.add(r);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("profile", Map.of("name", profile.getName(), "hardRules", hard, "preferences", soft));
        payload.put("pantry", pantryNames);
        payload.put("candidates", recipes);

        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new AgentException("could not build the agent prompt", e);
        }
    }
}