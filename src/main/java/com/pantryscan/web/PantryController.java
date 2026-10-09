package com.pantryscan.web;

import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.UserProfile;
import com.pantryscan.repository.PantryItemRepository;
import com.pantryscan.repository.UserProfileRepository;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsClient;
import com.pantryscan.service.safety.SafetyChecker;
import com.pantryscan.service.safety.SafetyVerdict;
import com.pantryscan.service.nutrition.NutritionRating;
import com.pantryscan.service.nutrition.NutritionalScorer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList; 
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/*
 The pantry page for one profile. No login in Milestone 1: the profile id
 in the URL is the user, so every route hangs off /profiles/{id}/pantry.

   GET  .../pantry                       list items + safety verdict each
   POST .../pantry/scan                  barcode -> Open Food Facts -> save
   POST .../pantry                       manual add (name, ingredients, qty, unit)
   POST .../pantry/{itemId}/quantity     change quantity and unit
   POST .../pantry/{itemId}/delete       remove

 Every POST ends in "redirect:" back to the GET (post-redirect-get), so a
 browser refresh never re-submits. One-shot messages ("Added Nutella",
 "Barcode not found") ride along as flash attributes: they survive exactly
 one redirect and then disappear.
 */
@Controller
@RequestMapping("/profiles/{profileId}/pantry")
public class PantryController {

    private final UserProfileRepository profiles;
    private final PantryItemRepository items;
    private final OpenFoodFactsClient openFoodFacts;
    private final SafetyChecker safety;
    private final NutritionalScorer nutritionalScorer;

    /**
     * Creates a new pantry controller.
     */
    public PantryController(UserProfileRepository profiles, PantryItemRepository items,
                            OpenFoodFactsClient openFoodFacts, SafetyChecker safety, NutritionalScorer nutritionalScorer) {
        this.profiles = profiles;
        this.items = items;
        this.openFoodFacts = openFoodFacts;
        this.safety = safety;
        this.nutritionalScorer = nutritionalScorer;
    }

    /**
     * Lists the pantry items for the given profile.
     */
    @GetMapping
    public String list(@PathVariable long profileId, Model model) {
        UserProfile profile = loadProfile(profileId);
        List<PantryItem> pantry = items.findByUser(profileId);

        // Map keyed by item id keeps the template simple: verdicts[item.id].
        Map<Long, SafetyVerdict> verdicts = new LinkedHashMap<>();
        for (PantryItem item : pantry) {
            verdicts.put(item.getId(), safety.check(item, profile));
        }

        //Nutrition scoring per item, same shape: the scorer returns a list of ratings, and we only want the first one (the best one). If there are no ratings, we store null. The map is keyed by item id for easy lookup in the template.
        Map<Long, NutritionRating> ratings = new LinkedHashMap<>();
        for (PantryItem item : pantry) {
            List<NutritionRating> scored = nutritionalScorer.score(item.getNutrition());
            NutritionRating rating;
            if (scored.isEmpty()) {
                rating = null;
            } else {
                rating = scored.get(0);
            }
            ratings.put(item.getId(), rating);
        }

        model.addAttribute("profile", profile);
        model.addAttribute("items", pantry);
        model.addAttribute("verdicts", verdicts);
        model.addAttribute("ratings", ratings);
        return "pantry";
    }

    /**
     * Scans a barcode, looks it up in Open Food Facts, and adds it to the pantry.
     * If the barcode is not found the user is redirected back to the pantry page
     * with a flash message indicating that the item was not found.
     */
    @PostMapping("/scan")
    public String scan(@PathVariable long profileId, @RequestParam String barcode,
                       RedirectAttributes flash) {
        loadProfile(profileId);
        String code = barcode.strip();

        Optional<PantryItem> found = openFoodFacts.lookup(code);
        if (found.isEmpty()) {
            // Clear message + hand the barcode to the manual form so the user can type it in
            flash.addFlashAttribute("notFound", code);
            return redirect(profileId);
        }

        PantryItem item = items.save(profileId, found.get());
        flash.addFlashAttribute("message", "Added " + item.getName() + " from Open Food Facts");
        return redirect(profileId);
    }

    /**
     * Adds an item to the pantry manually.
     */
    @PostMapping
    public String addManually(@PathVariable long profileId,
                              @RequestParam String name,
                              @RequestParam(defaultValue = "") String barcode,
                              @RequestParam(defaultValue = "") String ingredients,
                              @RequestParam(defaultValue = "1") double quantity,
                              @RequestParam(defaultValue = "count") String unit,
                              RedirectAttributes flash) {
        loadProfile(profileId);

        // Manual items carry no allergen declaration and no nutrition. Empty
        // ingredients = "unknown", never "safe" — SafetyChecker treats it as
        // NO_INFO, and that is the honest answer for a hand-typed item.
        String code;
        if (barcode.isBlank()) {
            code = null;  
        } else {
            code = barcode.strip();
        }
        
        PantryItem item = new PantryItem(
                name.strip(), code,
                splitIngredients(ingredients), Set.of(),
                NutritionFacts.empty(),quantity, unit.strip()
                );

        items.save(profileId, item);
        flash.addFlashAttribute("message", "Added " + item.getName());
        return redirect(profileId);
    }

    /**
     * Updates the quantity of an item in the pantry.
     */
    @PostMapping("/{itemId}/quantity")
    public String updateQuantity(@PathVariable long profileId, @PathVariable long itemId,
                                 @RequestParam double quantity, @RequestParam String unit,
                                 RedirectAttributes flash) {
        PantryItem current = loadItem(profileId, itemId);

        // Create a new item with the same name, barcode, ingredients, allergens,
        // and nutrition, but with the new quantity and unit
        PantryItem updated = new PantryItem(
                current.getName(), current.getBarcode(), current.getIngredients(),
                current.getDeclaredAllergens(), current.getDeclaredTraces(),
                current.getNutrition(), quantity, unit.strip());
        updated.assignId(itemId);

        items.save(profileId, updated);
        flash.addFlashAttribute("message", "Updated " + updated.getName()
                + " to " + quantity + " " + unit);
        return redirect(profileId);
    }

    /**
     * Deletes an item from the pantry.
     */
    @PostMapping("/{itemId}/delete")
    public String delete(@PathVariable long profileId, @PathVariable long itemId,
                         RedirectAttributes flash) {
        PantryItem item = loadItem(profileId, itemId);
        items.deleteById(itemId);
        flash.addFlashAttribute("message", "Removed " + item.getName());
        return redirect(profileId);
    }

    /**
     * Loads a profile by id, throwing 404 if it doesn't exist.
     */
    private UserProfile loadProfile(long id) {
        Optional<UserProfile> maybe = profiles.findById(id);
        if (maybe.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no profile " + id);
        }
        return maybe.get();
    }

    /**
     * Loads an item by id, throwing 404 if it doesn't exist or belongs to someone else.
     */
    private PantryItem loadItem(long profileId, long itemId) {
        Optional<PantryItem> maybe = items.findByIdAndUser(itemId, profileId);
        if (maybe.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "no item " + itemId + " in pantry " + profileId);
        }
        return maybe.get();
    }

    /**
     * Splits a string of ingredients into a list, stripping whitespace and filtering out empty strings.
     */
    private static List<String> splitIngredients(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split(",")) {
            String s = part.strip();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    private static String redirect(long profileId) {
        return "redirect:/profiles/" + profileId + "/pantry";
    }
}