package com.pantryscan.web.api.response;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.PantryItem;
import com.pantryscan.service.nutrition.NutritionRating;
import com.pantryscan.service.pantry.PantryEntry;
import com.pantryscan.service.safety.SafetyVerdict;

import java.util.List;


/**
 * Represents a pantry item response in the API.
 * 
 * Built from a PantryEntry, never sent as the domain object itself.
 * rating is null when there is no nutrition data; the JS shows a dash.
 *
 * @param id        The unique identifier of the pantry item.
 * @param name      The name of the pantry item.
 * @param barcode   The barcode of the pantry item.
 * @param quantity  The quantity of the pantry item.
 * @param unit      The unit of measurement for the quantity.
 * @param allergens A list of allergens associated with the pantry item.
 * @param verdict   The safety verdict for the pantry item.
 * @param rating    The nutrition rating for the pantry item (nullable).
 */
public record PantryItemResponse(long id, String name, String barcode, double quantity, String unit,
                                 List<String> allergens, Verdict verdict, Rating rating) {

    public record Verdict(String status, String summary, boolean passed) {
        static Verdict from(SafetyVerdict v) {
            return new Verdict(v.status().name(), v.summary(), v.passed());
        }
    }

    public record Rating(String standard, int points, String grade) {
        static Rating from(NutritionRating r) {
            return new Rating(r.standard(), r.points(), String.valueOf(r.grade()));
        }
    }

    public static PantryItemResponse from(PantryEntry entry) {
        PantryItem item = entry.item();

        Rating rating;
        if (entry.rating() == null) {
            rating = null;
        } else {
            rating = Rating.from(entry.rating());
        }

        return new PantryItemResponse(
                item.getId(), item.getName(), item.getBarcode(),
                item.getQuantity(), item.getUnit(),
                item.getDeclaredAllergens().stream().map(Allergen::displayName).sorted().toList(),
                Verdict.from(entry.verdict()),
                rating);
    }
}