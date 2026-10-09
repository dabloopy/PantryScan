package com.pantryscan.model;

import java.util.Objects;

/*
 One broken rule, with enough detail to show the user WHY.

   restriction -> the rule that was broken ("allergic to milk")
   food        -> the recipe ingredient or product that broke it ("parmesan")
   reason      -> how we know (see Reason)
   detail      -> human-readable evidence ("contains milk ('parmesan')")
 */
public record Violation(Restriction restriction, String food, Reason reason, String detail) {

    public enum Reason {
        // the label / Open Food Facts lists the allergen
        DECLARED,
        // a keyword was found in the ingredient text
        INGREDIENT,
        // "may contain" / "made in a facility that ..." -- cross-contamination
        MAY_CONTAIN,
        // no ingredient list at all, so the rule can't be confirmed
        NO_INFO,
        // a soft rule: the user just doesn't like it
        DISLIKED
    }

    public Violation {
        Objects.requireNonNull(restriction, "restriction");
        Objects.requireNonNull(food, "food");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(detail, "detail");
    }

    public boolean isHard() {
        return restriction.isHard();
    }

    // "parmesan: contains milk ('parmesan') [vegan]"
    public String message() {
        return food + ": " + detail + " [" + restriction.describe() + "]";
    }

    @Override
    public String toString() {
        return message();
    }
}
