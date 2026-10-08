package com.pantryscan.web;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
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
 Web layer only: controller + Thymeleaf, no DataSource, no Docker.
 Repositories and the OFF client are Mockito mocks we script per test.
 SafetyChecker is the real bean (@Import) -- it's pure logic and the
 verdict column is the point of the page.
 */
@WebMvcTest(PantryController.class)
@Import(SafetyChecker.class)
class PantryControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean UserProfileRepository profiles;
    @MockitoBean PantryItemRepository items;
    @MockitoBean OpenFoodFactsClient openFoodFacts;

    private UserProfile brian;

    @BeforeEach
    void profileExists() {
        brian = new UserProfile("Brian");
        brian.assignId(1);
        brian.add(Restriction.allergy(Allergen.MILK));
        when(profiles.findById(1)).thenReturn(Optional.of(brian));
    }

    // A saved item with the given id. Ingredients = its own name, so the
    // safety checker has something to read.
    private static PantryItem item(long id, String name, Set<Allergen> allergens) {
        PantryItem i = new PantryItem(name, null, List.of(name.toLowerCase()), allergens,
                NutritionFacts.empty(), 1, "count");
        i.assignId(id);
        return i;
    }

    @Test
    void listShowsItemsWithVerdicts() throws Exception {
        when(items.findByUser(1)).thenReturn(List.of(
                item(10, "Rice", Set.of()),
                item(11, "Butter", Set.of(Allergen.MILK))));

        mvc.perform(get("/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rice")))
                .andExpect(content().string(containsString("Butter")))
                // Butter declares MILK and Brian is allergic -> FAIL in the table
                .andExpect(content().string(containsString("FAIL")));
    }

    @Test
    void scanFoundSavesAndRedirects() throws Exception {
        PantryItem nutella = item(0, "Nutella", Set.of(Allergen.MILK));
        when(openFoodFacts.lookup("3017620422003")).thenReturn(Optional.of(nutella));
        when(items.save(eq(1L), any())).thenAnswer(inv -> inv.getArgument(1));

        mvc.perform(post("/profiles/1/pantry/scan").param("barcode", "3017620422003"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", containsString("Nutella")));

        verify(items).save(1L, nutella);
    }

    @Test
    void scanNotFoundRedirectsWithBarcodeForManualForm() throws Exception {
        when(openFoodFacts.lookup("000")).thenReturn(Optional.empty());

        mvc.perform(post("/profiles/1/pantry/scan").param("barcode", "000"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("notFound", "000"));

        verify(items, never()).save(any(Long.class), any());
    }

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
        assertThat(saved.getValue().getId()).isEqualTo(10);   // same row, not a new one
        assertThat(saved.getValue().getQuantity()).isEqualTo(500);
        assertThat(saved.getValue().getUnit()).isEqualTo("g");
    }

    @Test
    void deleteRemovesOwnItem() throws Exception {
        PantryItem rice = item(10, "Rice", Set.of());
        when(items.findByIdAndUser(10, 1)).thenReturn(Optional.of(rice));

        mvc.perform(post("/profiles/1/pantry/10/delete"))
                .andExpect(redirectedUrl("/profiles/1/pantry"))
                .andExpect(flash().attribute("message", containsString("Rice")));

        verify(items).deleteById(10);
    }

    @Test
    void deleteOfAnotherUsersItemIs404() throws Exception {
        // Unstubbed findByIdAndUser(10, 2) returns Optional.empty() by Mockito
        // default -- exactly what the scoped query does for a non-owner.
        mvc.perform(post("/profiles/2/pantry/10/delete"))
                .andExpect(status().isNotFound());

        verify(items, never()).deleteById(any(Long.class));
    }

    @Test
    void unknownProfileIs404() throws Exception {
        when(profiles.findById(99)).thenReturn(Optional.empty());
        mvc.perform(get("/profiles/99/pantry")).andExpect(status().isNotFound());
    }
}