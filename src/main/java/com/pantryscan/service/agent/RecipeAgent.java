package com.pantryscan.service.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pantryscan.model.FoodLabel;
import com.pantryscan.model.Violation;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.RecipeSummary;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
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

    // ---- the call -------------------------------------------------------

    /**
     * Rank and annotate the candidates for this user. Candidates MUST already
     * have passed SafetyChecker — this method trusts that, and re-checks only
     * what the model adds (its choice of ids and its substitutions).
     *
     * @throws AgentException if the model is unavailable or its reply isn't
     *                        the JSON we asked for
     */
    public AgentSuggestions suggest(UserProfile profile, List<PantryItem> pantry, List<RecipeSummary> candidates) {
        if (candidates.isEmpty()) {
            return new AgentSuggestions(List.of(), List.of());   // nothing to rank; don't spend a call
        }
        String reply = client.complete(SYSTEM_PROMPT, buildUserPrompt(profile, pantry, candidates));
        Reply parsed = parse(reply);
        return verify(parsed, profile, pantry, candidates);
    }

    // ---- parse ----------------------------------------------------------

    /*
    The shape we asked the model for. Private: nothing outside this class
    should depend on the wire format. ignoreUnknown so an extra field the
    model adds doesn't fail the whole reply.
    */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Reply(List<ReplySuggestion> suggestions) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReplySuggestion(Long recipeId, String reason, List<ReplySubstitution> substitutions) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReplySubstitution(String missing, String useInstead, String note) {}

    Reply parse(String reply) {
        String body = stripFences(reply);
        try {
            Reply parsed = json.readValue(body, Reply.class);
            if (parsed == null || parsed.suggestions() == null) {
                throw new AgentException("agent reply had no suggestions field");
            }
            return parsed;
        } catch (JsonProcessingException e) {
            throw new AgentException("agent reply was not the JSON we asked for: " + e.getOriginalMessage(), e);
        }
    }

    // Models sometimes wrap JSON in ```json ... ``` despite being told not to.
    // Tolerate it rather than fail the demo over formatting.
    static String stripFences(String s) {
        String t = s == null ? "" : s.strip();
        if (t.startsWith("```")) {
            t = t.substring(t.indexOf('\n') + 1);          // drop the ```json line
            int end = t.lastIndexOf("```");
            if (end >= 0) {
                t = t.substring(0, end);
            }
        }
        return t.strip();
    }

    // ---- verify ---------------------------------------------------------

    /**
     * The "after" half of "hard constraints enforced before AND after the
     * model". Three checks:
     *   - every recipeId must be one we sent (the model can't invent recipes)
     *   - every substitute must be something actually in the pantry
     *   - every substitute must pass the profile's hard restrictions
     * Anything that fails is dropped and the reason kept for the UI.
     */
    AgentSuggestions verify(Reply reply, UserProfile profile, List<PantryItem> pantry, List<RecipeSummary> candidates) {
        Map<Long, RecipeSummary> byId = new LinkedHashMap<>();
        for (RecipeSummary c : candidates) {
            byId.put(c.id(), c);
        }

        List<AgentSuggestions.Suggestion> kept = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        Set<Long> seen = new HashSet<>();

        for (ReplySuggestion s : reply.suggestions()) {
            if (s == null || s.recipeId() == null || !byId.containsKey(s.recipeId())) {
                dropped.add("recipe " + (s == null ? "?" : s.recipeId()) + ": not one of the candidates");
                continue;
            }
            if (!seen.add(s.recipeId())) {
                continue;   // duplicate id; keep the first (higher-ranked) one
            }

            List<AgentSuggestions.Substitution> safeSubs = new ArrayList<>();
            if (s.substitutions() != null) {
                for (ReplySubstitution sub : s.substitutions()) {
                    Optional<String> problem = substitutionProblem(sub, profile, pantry);
                    if (problem.isPresent()) {
                        dropped.add("substitute '" + sub.useInstead() + "' for '" + sub.missing() + "': " + problem.get());
                    } else {
                        safeSubs.add(new AgentSuggestions.Substitution(sub.missing(), sub.useInstead(), sub.note()));
                    }
                }
            }

            String reason = s.reason() == null || s.reason().isBlank() ? "Recommended by the agent." : s.reason().strip();
            kept.add(new AgentSuggestions.Suggestion(s.recipeId(), byId.get(s.recipeId()).title(), reason, safeSubs));
        }
        return new AgentSuggestions(kept, dropped);
    }

    // Empty if the substitute is fine; otherwise why it was rejected.
    private static Optional<String> substitutionProblem(ReplySubstitution sub, UserProfile profile, List<PantryItem> pantry) {
        if (sub == null || sub.useInstead() == null || sub.useInstead().isBlank()) {
            return Optional.of("no substitute named");
        }
        if (!inPantry(sub.useInstead(), pantry)) {
            return Optional.of("not in the pantry");
        }
        // Same check RecipeSearchService applies to a typed ingredient.
        FoodLabel label = FoodLabel.ofRecipeIngredient(sub.useInstead());
        for (Restriction r : profile.getHardRestrictions()) {
            Optional<Violation> v = r.check(label);
            if (v.isPresent()) {
                return Optional.of(v.get().detail());
            }
        }
        return Optional.empty();
    }

    private static boolean inPantry(String ingredient, List<PantryItem> pantry) {
        String wanted = ingredient.strip().toLowerCase();
        for (PantryItem item : pantry) {
            if (item.getName().toLowerCase().contains(wanted) || item.hasIngredient(wanted)) {
                return true;
            }
        }
        return false;
    }
}