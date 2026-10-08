package com.pantryscan.web;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.service.profile.UserProfileService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/*
 The profile pages. No login in Milestone 1: the profile id in the URL is
 the user (same as the pantry page).

   GET  /                        list profiles + "new profile" form
   POST /profiles                create a profile
   GET  /profiles/{id}           edit name, allergies, diets, dislikes
   POST /profiles/{id}           save that form
   POST /profiles/{id}/delete    remove the profile (pantry goes with it, ON DELETE CASCADE)

 Every POST redirects (post-redirect-get) with a one-shot flash message.
 Unknown ids 404 through ProfileNotFoundException.
 */
@Controller
public class ProfileController {

    private final UserProfileService profiles;

    public ProfileController(UserProfileService profiles) {
        this.profiles = profiles;
    }

    /**
     * Lists every profile.
     */
    @GetMapping("/")
    public String list(Model model) {
        model.addAttribute("profiles", profiles.list());
        return "profiles";
    }

    /**
     * Creates a profile with just a name, then opens it so the user can
     * fill in allergies, diets, and dislikes.
     */
    @PostMapping("/profiles")
    public String create(@RequestParam(defaultValue = "") String name, RedirectAttributes flash) {
        if (name.isBlank()) {
            flash.addFlashAttribute("error", "Name is required");
            return "redirect:/";
        }
        UserProfile profile = profiles.create(name);
        flash.addFlashAttribute("message", "Created " + profile.getName());
        return redirect(profile.getId());
    }

    /**
     * Shows the edit form, with the profile's current choices filled in.
     */
    @GetMapping("/profiles/{id}")
    public String show(@PathVariable long id, Model model) {
        UserProfile profile = profiles.get(id);

        // Split the restrictions back into the three form fields
        Set<Allergen> allergies = EnumSet.noneOf(Allergen.class);
        Set<DietType> diets = EnumSet.noneOf(DietType.class);
        List<String> dislikes = new ArrayList<>();
        for (Restriction r : profile.getRestrictions()) {
            switch (r.kind()) {
                case ALLERGEN -> allergies.add(Allergen.valueOf(r.value()));
                case DIET -> diets.add(DietType.valueOf(r.value()));
                case DISLIKE -> dislikes.add(r.value());
            }
        }
        dislikes.sort(null);

        model.addAttribute("profile", profile);
        model.addAttribute("allAllergens", Allergen.values());
        model.addAttribute("allDiets", DietType.values());
        model.addAttribute("allergies", allergies);
        model.addAttribute("diets", diets);
        model.addAttribute("dislikes", String.join(", ", dislikes));
        return "profile";
    }

    /**
     * Saves the whole form: name plus every preference. Unticked boxes are
     * not sent by the browser, so a missing list means "none".
     */
    @PostMapping("/profiles/{id}")
    public String update(@PathVariable long id,
                         @RequestParam(defaultValue = "") String name,
                         @RequestParam(required = false) Set<Allergen> allergies,
                         @RequestParam(required = false) Set<DietType> diets,
                         @RequestParam(defaultValue = "") String dislikes,
                         RedirectAttributes flash) {
        if (name.isBlank()) {
            // Check the profile exists first so a bad id is still a 404
            profiles.get(id);
            flash.addFlashAttribute("error", "Name is required");
            return redirect(id);
        }
        profiles.rename(id, name);
        UserProfile saved = profiles.updatePreferences(id,
                allergies == null ? Set.of() : allergies,
                diets == null ? Set.of() : diets,
                splitDislikes(dislikes));
        flash.addFlashAttribute("message", "Saved " + saved.getName());
        return redirect(id);
    }

    /**
     * Deletes a profile and, through the foreign key, its pantry.
     */
    @PostMapping("/profiles/{id}/delete")
    public String delete(@PathVariable long id, RedirectAttributes flash) {
        String name = profiles.get(id).getName();
        profiles.delete(id);
        flash.addFlashAttribute("message", "Deleted " + name);
        return "redirect:/";
    }

    /**
     * Splits comma-separated dislikes, dropping blanks.
     */
    private static Set<String> splitDislikes(String text) {
        Set<String> out = new LinkedHashSet<>();
        for (String part : text.split(",")) {
            String s = part.strip();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    private static String redirect(long id) {
        return "redirect:/profiles/" + id;
    }
}
