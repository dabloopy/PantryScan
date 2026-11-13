package com.pantryscan.service.agent;

import java.util.List;

/**
 * What the agent returns after re-verification.
 *
 * suggestions -> recipes the model ranked, best first, each with a reason
 *                and substitutions for ingredients the pantry lacks
 * dropped     -> what the model proposed that our safety rules removed, and
 *                why. Shown to the user so the agent's filtering is visible,
 *                and useful in the live review to prove the model never has
 *                the last word on safety.
 */
public record AgentSuggestions(List<Suggestion> suggestions, List<String> dropped) {

    public AgentSuggestions {
        suggestions = List.copyOf(suggestions);
        dropped = List.copyOf(dropped);
    }

    public record Suggestion(long recipeId, String title, String reason, List<Substitution> substitutions) {
        public Suggestion {
            substitutions = substitutions == null ? List.of() : List.copyOf(substitutions);
        }
    }

    /** "You're missing X — use Y from your pantry instead, because Z." */
    public record Substitution(String missing, String useInstead, String note) {}
}