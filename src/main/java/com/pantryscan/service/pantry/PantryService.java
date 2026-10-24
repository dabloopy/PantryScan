package com.pantryscan.service.pantry;

import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.UserProfile;
import com.pantryscan.repository.PantryItemRepository;
import com.pantryscan.repository.UserProfileRepository;
import com.pantryscan.service.nutrition.NutritionRating;
import com.pantryscan.service.nutrition.NutritionalScorer;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsClient;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.safety.SafetyChecker;
import com.pantryscan.service.safety.SafetyVerdict;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/*
 Use cases for one profile's pantry: view it with verdicts, add by scan or
 by hand, change quantity, remove.

 The controller used to do all of this itself. Moving it here means:
   - the web layer only translates HTTP (params in, redirect out)
   - the same operations can be exposed as JSON later without copying logic
   - "profile not found" and "item not found" are exceptions with a status,
     not if/else in every handler

 Ownership: every item operation goes through findByIdAndUser, so an item
 that exists but belongs to another profile is a 404 here, same as before.
 */
@Service
public class PantryService {

    private final UserProfileRepository profiles;
    private final PantryItemRepository items;
    private final OpenFoodFactsClient openFoodFacts;
    private final SafetyChecker safety;
    private final NutritionalScorer scorer;

    public PantryService(UserProfileRepository profiles, PantryItemRepository items,
                         OpenFoodFactsClient openFoodFacts, SafetyChecker safety,
                         NutritionalScorer scorer) {
        this.profiles = profiles;
        this.items = items;
        this.openFoodFacts = openFoodFacts;
        this.safety = safety;
        this.scorer = scorer;
    }

    /**
     * The pantry page's data: profile plus one entry per item, oldest first,
     * each with its safety verdict and Nutri-Score (null when unknown).
     */
    public PantryView view(long profileId) {
        UserProfile profile = loadProfile(profileId);
        List<PantryEntry> entries = new ArrayList<>();
        for (PantryItem item : items.findByUser(profileId)) {
            SafetyVerdict verdict = safety.check(item, profile);
            entries.add(new PantryEntry(item, verdict, firstRating(item)));
        }
        return new PantryView(profile, entries);
    }

    /**
     * Looks the barcode up on Open Food Facts and, if found, saves it to the
     * pantry. Empty means "not found" -- the caller decides what to tell the user.
     */
    public Optional<PantryItem> scan(long profileId, String barcode) {
        loadProfile(profileId);
        Optional<PantryItem> found = openFoodFacts.lookup(barcode.strip());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(items.save(profileId, found.get()));
    }

    /**
     * Adds a hand-entered item.
     *
     * Hand-entered items carry no allergen declaration and no nutrition.
     * If the user typed no ingredients, the name IS the ingredient list:
     * "Peanuts" still fails a nut-free profile, "Rice" passes. A scanned
     * product with no ingredient list stays NO_INFO -> FAIL; this rule is
     * only for things the user typed themselves and therefore vouches for.
     */
    public PantryItem addManually(long profileId, String name, String barcode,
                                  String ingredients, double quantity, String unit) {
        loadProfile(profileId);

        String code;
        if (barcode == null || barcode.isBlank()) {
            code = null;
        } else {
            code = barcode.strip();
        }

        List<String> list = splitIngredients(ingredients);
        if (list.isEmpty()) {
            list = List.of(name.strip());
        }

        PantryItem item = new PantryItem(
                name.strip(), code, list, Set.of(),
                NutritionFacts.empty(), quantity, unit.strip());
        return items.save(profileId, item);
    }

    /**
     * Changes quantity and unit. unit is final on PantryItem, so this builds
     * a new item with every other field copied and the same id, then saves.
     */
    public PantryItem updateQuantity(long profileId, long itemId, double quantity, String unit) {
        PantryItem current = loadItem(profileId, itemId);
        PantryItem updated = new PantryItem(
                current.getName(), current.getBarcode(), current.getIngredients(),
                current.getDeclaredAllergens(), current.getDeclaredTraces(),
                current.getNutrition(), quantity, unit.strip());
        updated.assignId(itemId);
        return items.save(profileId, updated);
    }

    /** Removes the item and returns it, so the caller can name it in a message. */
    public PantryItem delete(long profileId, long itemId) {
        PantryItem item = loadItem(profileId, itemId);
        items.deleteById(itemId);
        return item;
    }

    // --- helpers ---

    private UserProfile loadProfile(long id) {
        return profiles.findById(id).orElseThrow(() -> new ProfileNotFoundException(id));
    }

    private PantryItem loadItem(long profileId, long itemId) {
        return items.findByIdAndUser(itemId, profileId)
                .orElseThrow(() -> new PantryItemNotFoundException(profileId, itemId));
    }

    // The scorer returns one rating per standard that could be computed.
    // Today there is one standard, so take the first; empty list -> null.
    private NutritionRating firstRating(PantryItem item) {
        List<NutritionRating> scored = scorer.score(item.getNutrition());
        if (scored.isEmpty()) {
            return null;
        }
        return scored.get(0);
    }

    // "Sugar, palm oil , ,hazelnuts" -> [Sugar, palm oil, hazelnuts]
    private static List<String> splitIngredients(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String part : text.split(",")) {
            String s = part.strip();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }
}