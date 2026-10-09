package com.pantryscan.web;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Nutrient;
import com.pantryscan.service.nutrition.NutritionalScorer;
import com.pantryscan.repository.PantryItemRepository;
import com.pantryscan.repository.UserProfileRepository;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsClient;
import com.pantryscan.service.safety.SafetyChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 Tests PantryController through fake HTTP requests, without a server.

 @WebMvcTest(PantryController.class) boots only the web slice of Spring:
 this one controller, the Thymeleaf engine, and MockMvc. No DataSource, no
 Flyway, no Docker. Anything the controller needs injected has to be
 provided here -- that's what the @MockitoBean fields are for.

  @Import({SafetyChecker.class, NutritionalScorer.class}) pulls in the REAL
 checker and scorer. Both are pure logic with no dependencies, and PASS/FAIL
 and the Nutri-Score grade are the point of the page, so mocking them would
 test nothing.

 Pattern in every test: arrange (stub the mocks with when(...)), act
 (mvc.perform(...)), assert (andExpect on the response, verify on the mocks).
 */
@WebMvcTest(PantryController.class)
@Import({SafetyChecker.class, NutritionalScorer.class})
class PantryControllerTest {

    @Autowired MockMvc mvc;                          // fake HTTP client
    @MockitoBean UserProfileRepository profiles;     // Mockito mocks replace the
    @MockitoBean PantryItemRepository items;         // real beans in the context
    @MockitoBean OpenFoodFactsClient openFoodFacts;

    private UserProfile brian;

    // Runs before every test. Brian (id 1) exists and is allergic to milk.
    // A Mockito mock returns null/empty for anything not stubbed, so
    // profiles.findById(anythingElse) is Optional.empty() by default.
    @BeforeEach
    void profileExists() {
        brian = new UserProfile("Brian");
        brian.assignId(1);
        brian.add(Restriction.allergy(Allergen.MILK));
        when(profiles.findById(1)).thenReturn(Optional.of(brian));
    }

    // Builds a saved-looking item. Its own name is its ingredient list so
    // the safety checker has text to scan. id 0 = "not saved yet".
    private static PantryItem item(long id, String name, Set<Allergen> allergens) {
        PantryItem i = new PantryItem(name, null, List.of(name.toLowerCase()), allergens,
                NutritionFacts.empty(), 1, "count");
        i.assignId(id);
        return i;
    }

    // GET /profiles/1/pantry renders both items, and Butter (declares MILK)
    // shows FAIL because Brian is allergic. Proves the template, the
    // verdicts map, and the real SafetyChecker are wired together.
    @Test
    void listShowsItemsWithVerdicts() throws Exception {
        when(items.findByUser(1)).thenReturn(List.of(
                item(10, "Rice", Set.of()),
                item(11, "Butter", Set.of(Allergen.MILK))));

        mvc.perform(get("/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rice")))
                .andExpect(content().string(containsString("Butter")))
                .andExpect(content().string(containsString("FAIL")));
    }

    // Same page, with one item carrying real nutrition data. Nutella's
    // per-100g values put it at Nutri-Score E; Rice has NutritionFacts.empty()
    // so its cell shows a dash. Proves the real NutritionalScorer is wired in.
    @Test
    void listShowsItemsWithVerdictsAndNutriScore() throws Exception {
        PantryItem nutella = new PantryItem("Nutella", null, List.of("sugar", "hazelnuts"),
                Set.of(Allergen.MILK), new NutritionFacts(Map.of(
                        Nutrient.ENERGY_KCAL, 539.0, Nutrient.SUGARS, 56.3,
                        Nutrient.SATURATED_FAT, 10.6, Nutrient.SALT, 0.107)),
                1, "count");
        nutella.assignId(11);
        when(items.findByUser(1)).thenReturn(List.of(item(10, "Rice", Set.of()), nutella));

        mvc.perform(get("/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("FAIL")))   // Nutella: milk
                .andExpect(content().string(containsString("E (")))    // Nutella: Nutri-Score E
                .andExpect(content().string(containsString("—")));     // Rice: no nutrition data
    }

    // Scan a barcode OFF knows -> item saved for Brian, redirect back,
    // flash message names the product.
    @Test
    void scanFoundSavesAndRedirects() throws Exception {
        PantryItem nutella = item(0, "Nutella", Set.of(Allergen.MILK));
        when(openFoodFacts.lookup("3017620422003")).thenReturn(Optional.of(nutella));
        // save() returns whatever it was given (argument index 1 = the item)
        when(items.save(eq(1L), any())).thenAnswer(inv -> inv.getArgument(1));

        mvc.perform(post("/profiles/1/pantry/scan").param("barcode", "3017620422003"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", containsString("Nutella")));

        verify(items).save(1L, nutella);   // and it was saved under Brian's id
    }

    // Scan a barcode OFF doesn't know -> nothing saved, redirect back,
    // the barcode rides along as "notFound" so the manual form pre-fills.
    @Test
    void scanNotFoundRedirectsWithBarcodeForManualForm() throws Exception {
        when(openFoodFacts.lookup("000")).thenReturn(Optional.empty());

        mvc.perform(post("/profiles/1/pantry/scan").param("barcode", "000"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("notFound", "000"));

        verify(items, never()).save(any(Long.class), any());
    }

    // Manual add: the controller builds the PantryItem from form fields.
    // ArgumentCaptor grabs the object that reached save() so we can check
    // every field, including the messy ingredient string being cleaned up.
    @Test
    void manualAddSplitsIngredientsAndSaves() throws Exception {
        when(items.save(eq(1L), any())).thenAnswer(inv -> inv.getArgument(1));

        mvc.perform(post("/profiles/1/pantry")
                        .param("name", "Granola")
                        .param("ingredients", "oats, honey,, almonds ")
                        .param("quantity", "350")
                        .param("unit", "g"))
                .andExpect(redirectedUrl("/profiles/1/pantry"));

        ArgumentCaptor<PantryItem> saved = ArgumentCaptor.forClass(PantryItem.class);
        verify(items).save(eq(1L), saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Granola");
        assertThat(saved.getValue().getIngredients()).containsExactly("oats", "honey", "almonds");
        assertThat(saved.getValue().getQuantity()).isEqualTo(350);
        assertThat(saved.getValue().getUnit()).isEqualTo("g");
        assertThat(saved.getValue().getDeclaredAllergens()).isEmpty();
        assertThat(saved.getValue().getBarcode()).isNull();   // blank field -> NULL, not ""
    }

    // Quantity/unit update rebuilds the item with the SAME id, so the
    // repository UPDATEs the existing row instead of INSERTing a new one.
    @Test
    void updateQuantityKeepsIdAndChangesUnit() throws Exception {
        PantryItem rice = item(10, "Rice", Set.of());
        when(items.findByIdAndUser(10, 1)).thenReturn(Optional.of(rice));
        when(items.save(eq(1L), any())).thenAnswer(inv -> inv.getArgument(1));

        mvc.perform(post("/profiles/1/pantry/10/quantity")
                        .param("quantity", "500").param("unit", "g"))
                .andExpect(redirectedUrl("/profiles/1/pantry"));

        ArgumentCaptor<PantryItem> saved = ArgumentCaptor.forClass(PantryItem.class);
        verify(items).save(eq(1L), saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(10);
        assertThat(saved.getValue().getQuantity()).isEqualTo(500);
        assertThat(saved.getValue().getUnit()).isEqualTo("g");
    }

    // Delete your own item: redirect + message + deleteById called.
    @Test
    void deleteRemovesOwnItem() throws Exception {
        PantryItem rice = item(10, "Rice", Set.of());
        when(items.findByIdAndUser(10, 1)).thenReturn(Optional.of(rice));

        mvc.perform(post("/profiles/1/pantry/10/delete"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", containsString("Rice")));

        verify(items).deleteById(10);
    }

    // Delete someone else's item: findByIdAndUser(10, 2) isn't stubbed, so
    // the mock returns Optional.empty() -- exactly what the real owner-scoped
    // query does. Controller turns that into 404 and never calls delete.
    @Test
    void deleteOfAnotherUsersItemIs404() throws Exception {
        mvc.perform(post("/profiles/2/pantry/10/delete"))
                .andExpect(status().isNotFound());

        verify(items, never()).deleteById(any(Long.class));
    }

    // Unknown profile id -> 404 (ResponseStatusException in loadProfile).
    @Test
    void unknownProfileIs404() throws Exception {
        when(profiles.findById(99)).thenReturn(Optional.empty());
        mvc.perform(get("/profiles/99/pantry")).andExpect(status().isNotFound());
    }
}