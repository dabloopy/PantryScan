package com.pantryscan.web;

import com.pantryscan.model.PantryItem;
import com.pantryscan.service.pantry.PantryService;
import com.pantryscan.service.pantry.PantryView;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

/*
 The pantry page for one profile. No login in Milestone 1: the profile id
 in the URL is the user, so every route hangs off /profiles/{id}/pantry.

   GET  .../pantry                       list items + safety verdict each
   POST .../pantry/scan                  barcode -> Open Food Facts -> save
   POST .../pantry                       manual add (name, ingredients, qty, unit)
   POST .../pantry/{itemId}/quantity     change quantity and unit
   POST .../pantry/{itemId}/delete       remove

 This class only translates HTTP: form fields in, redirect + flash message
 out. Everything else (lookups, checks, saving, 404s) is PantryService.
 Unknown profile or item ids surface as ProfileNotFoundException /
 PantryItemNotFoundException, which carry @ResponseStatus(NOT_FOUND).

 Every POST ends in "redirect:" back to the GET (post-redirect-get), so a
 browser refresh never re-submits. One-shot messages ride along as flash
 attributes: they survive exactly one redirect and then disappear.
 */
@Controller
@RequestMapping("/profiles/{profileId}/pantry")
public class PantryController {

    private final PantryService pantry;

    public PantryController(PantryService pantry) {
        this.pantry = pantry;
    }

    /**
     * Lists the pantry: one entry per item with its verdict and Nutri-Score.
     */
    @GetMapping
    public String list(@PathVariable long profileId, Model model) {
        PantryView view = pantry.view(profileId);
        model.addAttribute("profile", view.profile());
        model.addAttribute("entries", view.entries());
        return "pantry";
    }

    /**
     * Scans a barcode. Not found -> back to the page with the barcode handed
     * to the manual form so the user can type the item in instead.
     */
    @PostMapping("/scan")
    public String scan(@PathVariable long profileId, @RequestParam String barcode,
                       RedirectAttributes flash) {
        Optional<PantryItem> added = pantry.scan(profileId, barcode);
        if (added.isEmpty()) {
            flash.addFlashAttribute("notFound", barcode.strip());
        } else {
            flash.addFlashAttribute("message",
                    "Added " + added.get().getName() + " from Open Food Facts");
        }
        return redirect(profileId);
    }

    /**
     * Adds an item by hand. Blank ingredients are allowed: the service uses
     * the name as the ingredient list.
     */
    @PostMapping
    public String addManually(@PathVariable long profileId,
                              @RequestParam String name,
                              @RequestParam(defaultValue = "") String barcode,
                              @RequestParam(defaultValue = "") String ingredients,
                              @RequestParam(defaultValue = "1") double quantity,
                              @RequestParam(defaultValue = "count") String unit,
                              RedirectAttributes flash) {
        PantryItem item = pantry.addManually(profileId, name, barcode, ingredients, quantity, unit);
        flash.addFlashAttribute("message", "Added " + item.getName());
        return redirect(profileId);
    }

    /**
     * Changes quantity and unit of one item.
     */
    @PostMapping("/{itemId}/quantity")
    public String updateQuantity(@PathVariable long profileId, @PathVariable long itemId,
                                 @RequestParam double quantity, @RequestParam String unit,
                                 RedirectAttributes flash) {
        PantryItem updated = pantry.updateQuantity(profileId, itemId, quantity, unit);
        flash.addFlashAttribute("message", "Updated " + updated.getName()
                + " to " + quantity + " " + unit);
        return redirect(profileId);
    }

    /**
     * Removes one item.
     */
    @PostMapping("/{itemId}/delete")
    public String delete(@PathVariable long profileId, @PathVariable long itemId,
                         RedirectAttributes flash) {
        PantryItem removed = pantry.delete(profileId, itemId);
        flash.addFlashAttribute("message", "Removed " + removed.getName());
        return redirect(profileId);
    }

    private static String redirect(long profileId) {
        return "redirect:/profiles/" + profileId + "/pantry";
    }
}