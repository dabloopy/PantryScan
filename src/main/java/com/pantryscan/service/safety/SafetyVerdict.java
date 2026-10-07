package com.pantryscan.service.safety;

import com.pantryscan.model.Violation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/*
 The answer to "can this person eat this?"

   PASS -> no hard rule broken. May still carry warnings (dislikes).
   FAIL -> at least one hard rule broken. problems() says which, where, and why.

 There's deliberately no "maybe": a food we know nothing about FAILS, with
 reason NO_INFO, so it never reaches the AI as "safe".
 */
public record SafetyVerdict(Status status, List<Violation> problems, List<Violation> warnings) {

    public enum Status { PASS, FAIL }

    public SafetyVerdict {
        problems = List.copyOf(problems);
        warnings = List.copyOf(warnings);
        if ((status == Status.FAIL) == problems.isEmpty()) {
            throw new IllegalArgumentException("FAIL needs problems, PASS must have none");
        }
    }

    static SafetyVerdict of(List<Violation> problems, List<Violation> warnings) {
        return new SafetyVerdict(problems.isEmpty() ? Status.PASS : Status.FAIL, problems, warnings);
    }

    public boolean passed() {
        return status == Status.PASS;
    }

    // The ingredients/products to name to the user, in recipe order, no repeats.
    public Set<String> problemIngredients() {
        Set<String> names = new LinkedHashSet<>();
        for (Violation v : problems) {
            names.add(v.food());
        }
        return names;
    }

    // Disliked ingredients (soft: used to rank lower, never to exclude).
    public Set<String> dislikedIngredients() {
        Set<String> names = new LinkedHashSet<>();
        for (Violation v : warnings) {
            names.add(v.food());
        }
        return names;
    }

    // One line per problem, e.g. "FAIL - parmesan: contains milk ('parmesan') [vegan]"
    public String summary() {
        if (passed()) {
            return warnings.isEmpty() ? "PASS" : "PASS (dislikes: " + String.join(", ", dislikedIngredients()) + ")";
        }
        StringBuilder out = new StringBuilder("FAIL");
        for (Violation v : problems) {
            out.append("\n - ").append(v.message());
        }
        return out.toString();
    }
}
