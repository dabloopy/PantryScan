package com.pantryscan.web;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.service.nutrition.NutritionRating;
import com.pantryscan.service.pantry.PantryEntry;
import com.pantryscan.service.pantry.PantryItemNotFoundException;
import com.pantryscan.service.pantry.PantryService;
import com.pantryscan.service.pantry.PantryView;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.safety.SafetyChecker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 @WebMvcTest loads only the web layer: this controller, Thymeleaf, and
 MockMvc. The controller's one dependency, PantryService, is a Mockito mock,
 so these tests check HTTP translation only: params reach the service, the
 page renders what the service returns, and every POST redirects with the
 right flash message. The service's own logic is covered in PantryServiceTest.
 */
@WebMvcTest(PantryController.class)
class PantryControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean PantryService pantry;

    // --- fixtures ---

    private static UserProfile brian() {
        UserProfile p = new UserProfile("Brian");
        p.assignId(1L);
        p.add(Restriction.allergy(Allergen.MILK));
        return p;
    }

    private static PantryItem nutella() {
        PantryItem item = PantryItem.builder("Nutella")
                .barcode("3017620422003")
                .ingredients("Sugar", "Palm oil", "Hazelnuts", "Skimmed milk powder")
                .allergens(Allergen.MILK, Allergen.TREE_NUTS)
                .nutrition(new NutritionFacts(Map.of(
                        Nutrient.ENERGY_KCAL, 539.0, Nutrient.SUGARS, 56.3,
                        Nutrient.SATURATED_FAT, 10.6, Nutrient.SALT, 0.107)))
                .quantity(400, "g")
                .build();
        item.assignId(10L);
        return item;
    }

    private static PantryItem rice() {
        PantryItem item = PantryItem.builder("Jasmine rice").ingredients("Rice").quantity(1, "kg").build();
        item.assignId(11L);
        return item;
    }

    // A view as the real service would build it: real verdicts, one rating.
    private static PantryView view() {
        UserProfile brian = brian();
        SafetyChecker checker = new SafetyChecker();
        return new PantryView(brian, List.of(
                new PantryEntry(nutella(), checker.check(nutella(), brian),
                        new NutritionRating("Nutri-Score 2023", 31, 'E')),
                new PantryEntry(rice(), checker.check(rice(), brian), null)));
    }

    // --- GET ---

    @Test
    void listRendersVerdictAndNutriScorePerItem() throws Exception {
        when(pantry.view(1L)).thenReturn(view());

        mvc.perform(get("/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nutella")))
                .andExpect(content().string(containsString("label declares milk")))
                .andExpect(content().string(containsString("E (31)")))
                .andExpect(content().string(containsString("Jasmine rice")))
                .andExpect(content().string(containsString("PASS")))
                .andExpect(content().string(containsString("—")));   // no rating -> dash
    }

    @Test
    void listOfEmptyPantryShowsPlaceholder() throws Exception {
        when(pantry.view(1L)).thenReturn(new PantryView(brian(), List.of()));

        mvc.perform(get("/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nothing here yet")));
    }

    @Test
    void unknownProfileIs404() throws Exception {
        // @ResponseStatus(NOT_FOUND) on the exception does the mapping; no code in the controller.
        when(pantry.view(99L)).thenThrow(new ProfileNotFoundException(99L));

        mvc.perform(get("/profiles/99/pantry")).andExpect(status().isNotFound());
    }

    // --- scan ---

    @Test
    void scanFoundRedirectsWithMessage() throws Exception {
        when(pantry.scan(1L, "3017620422003")).thenReturn(Optional.of(nutella()));

        mvc.perform(post("/profiles/1/pantry/scan").param("barcode", "3017620422003"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", "Added Nutella from Open Food Facts"));
    }

    @Test
    void scanNotFoundHandsBarcodeToManualForm() throws Exception {
        when(pantry.scan(1L, " 000 ")).thenReturn(Optional.empty());

        mvc.perform(post("/profiles/1/pantry/scan").param("barcode", " 000 "))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("notFound", "000"))
                .andExpect(flash().attributeCount(1));
    }

    // --- manual add ---

    @Test
    void manualAddPassesFormFieldsToService() throws Exception {
        when(pantry.addManually(anyLong(), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(rice());

        mvc.perform(post("/profiles/1/pantry")
                        .param("name", "Jasmine rice")
                        .param("ingredients", "rice")
                        .param("quantity", "2")
                        .param("unit", "kg"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", "Added Jasmine rice"));

        // barcode defaults to "" when the field is absent; the service turns that into null
        verify(pantry).addManually(1L, "Jasmine rice", "", "rice", 2.0, "kg");
    }

    @Test
    void manualAddDefaultsQuantityAndUnit() throws Exception {
        when(pantry.addManually(anyLong(), anyString(), anyString(), anyString(), anyDouble(), anyString()))
                .thenReturn(rice());

        mvc.perform(post("/profiles/1/pantry").param("name", "Rice"))
                .andExpect(status().is3xxRedirection());

        verify(pantry).addManually(1L, "Rice", "", "", 1.0, "count");
    }

    // --- quantity / delete ---

    @Test
    void updateQuantityRedirectsWithMessage() throws Exception {
        PantryItem updated = PantryItem.builder("Nutella").ingredients("Sugar").quantity(200, "g").build();
        when(pantry.updateQuantity(1L, 10L, 200.0, "g")).thenReturn(updated);

        mvc.perform(post("/profiles/1/pantry/10/quantity").param("quantity", "200").param("unit", "g"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", "Updated Nutella to 200.0 g"));
    }

    @Test
    void deleteRedirectsWithMessage() throws Exception {
        when(pantry.delete(1L, 11L)).thenReturn(rice());

        mvc.perform(post("/profiles/1/pantry/11/delete"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", "Removed Jasmine rice"));
    }

    @Test
    void deleteOfAnotherUsersItemIs404() throws Exception {
        when(pantry.delete(1L, 10L)).thenThrow(new PantryItemNotFoundException(1L, 10L));

        mvc.perform(post("/profiles/1/pantry/10/delete")).andExpect(status().isNotFound());
    }
}