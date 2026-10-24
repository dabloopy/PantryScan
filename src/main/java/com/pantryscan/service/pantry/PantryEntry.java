package com.pantryscan.service.pantry;

import com.pantryscan.model.PantryItem;
import com.pantryscan.service.nutrition.NutritionRating;
import com.pantryscan.service.safety.SafetyVerdict;

/*
 One pantry row as the page shows it: the item plus what we computed about it.
 rating is null when no standard could be computed (no nutrition data) --
 the page shows a dash. verdict is never null: every item gets PASS or FAIL.
 */
public record PantryEntry(PantryItem item, SafetyVerdict verdict, NutritionRating rating) {
}