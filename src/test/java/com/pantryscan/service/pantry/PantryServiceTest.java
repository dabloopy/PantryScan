package com.pantryscan.service.pantry;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.repository.PantryItemRepository;
import com.pantryscan.repository.UserProfileRepository;
import com.pantryscan.service.nutrition.NutritionalScorer;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsClient;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.safety.SafetyChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/*
 PantryService with the I/O collaborators mocked (repositories, Open Food
 Facts) and the logic collaborators real (SafetyChecker, NutritionalScorer).
 No Spring context, no database: these run in milliseconds.
 */
class PantryServiceTest {

    UserProfileRepository profiles = mock(UserProfileRepository.class);
    PantryItemRepository items = mock(PantryItemRepository.class);
    OpenFoodFactsClient openFoodFacts = mock(OpenFoodFactsClient.class);

    PantryService service = new PantryService(
            profiles, items, openFoodFacts, new SafetyChecker(), new NutritionalScorer());

    UserProfile brian;

    @BeforeEach
    void profile() {
        brian = new UserProfile("Brian");
        brian.assignId(1L);
        brian.add(Restriction.allergy(Allergen.MILK));
        brian.add(Restriction.diet(DietType.NUT_FREE));
        when(profiles.findById(1L)).thenReturn(Optional.of(brian));
        // The real repository returns the item it was given; the mock must too.
        when(items.save(eq(1L), any())).thenAnswer(inv -> inv.getArgument(1));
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
        PantryItem item = PantryItem.builder("Jasmine rice")
                .ingredients("Rice")
                .quantity(1, "kg")
                .build();
        item.assignId(11L);
        return item;
    }

    // --- view ---

    @Test
    void viewPairsEachItemWithVerdictAndRating() {
        when(items.findByUser(1L)).thenReturn(List.of(nutella(), rice()));

        PantryView view = service.view(1L);

        assertEquals("Brian", view.profile().getName());
        assertEquals(2, view.entries().size());

        PantryEntry first = view.entries().get(0);
        assertEquals("Nutella", first.item().getName());
        assertFalse(first.verdict().passed());
        assertEquals('E', first.rating().grade());

        PantryEntry second = view.entries().get(1);
        assertTrue(second.verdict().passed());
        assertNull(second.rating());          // no nutrition data -> no rating
    }

    @Test
    void viewOfUnknownProfileThrows() {
        when(profiles.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ProfileNotFoundException.class, () -> service.view(99L));
    }

    // --- scan ---

    @Test
    void scanSavesWhatOpenFoodFactsReturns() {
        when(openFoodFacts.lookup("3017620422003")).thenReturn(Optional.of(nutella()));

        Optional<PantryItem> added = service.scan(1L, " 3017620422003 ");

        assertTrue(added.isPresent());
        verify(items).save(eq(1L), any());
    }

    @Test
    void scanOfUnknownBarcodeSavesNothing() {
        when(openFoodFacts.lookup("000")).thenReturn(Optional.empty());

        assertTrue(service.scan(1L, "000").isEmpty());
        verify(items, org.mockito.Mockito.never()).save(eq(1L), any());
    }

    // --- addManually: the NO_INFO rule ---

    @Test
    void manualAddSplitsIngredientsAndStripsBarcode() {
        service.addManually(1L, " Trail mix ", " 12345 ", "peanuts, raisins, , salt", 2, "count");

        ArgumentCaptor<PantryItem> saved = ArgumentCaptor.forClass(PantryItem.class);
        verify(items).save(eq(1L), saved.capture());
        assertEquals("Trail mix", saved.getValue().getName());
        assertEquals("12345", saved.getValue().getBarcode());
        assertEquals(List.of("peanuts", "raisins", "salt"), saved.getValue().getIngredients());
    }

    @Test
    void manualAddWithBlankIngredientsUsesTheNameAsTheIngredient() {
        service.addManually(1L, "Peanuts", "", "", 1, "count");

        ArgumentCaptor<PantryItem> saved = ArgumentCaptor.forClass(PantryItem.class);
        verify(items).save(eq(1L), saved.capture());
        assertNull(saved.getValue().getBarcode());
        assertEquals(List.of("Peanuts"), saved.getValue().getIngredients());

        // And the point of the rule: the name is enough for the checker to judge.
        assertFalse(new SafetyChecker().check(saved.getValue(), brian).passed());
        assertTrue(new SafetyChecker().check(saved.getValue(), brian)
                .summary().contains("contains peanuts"));
    }

    @Test
    void manualAddOfWholeFoodPassesOnNameAlone() {
        service.addManually(1L, "Rice", "", "", 1, "kg");

        ArgumentCaptor<PantryItem> saved = ArgumentCaptor.forClass(PantryItem.class);
        verify(items).save(eq(1L), saved.capture());
        assertTrue(new SafetyChecker().check(saved.getValue(), brian).passed());
    }

    // --- updateQuantity / delete: ownership ---

    @Test
    void updateQuantityKeepsIdAndChangesUnit() {
        when(items.findByIdAndUser(10L, 1L)).thenReturn(Optional.of(nutella()));

        PantryItem updated = service.updateQuantity(1L, 10L, 200, " g ");

        assertEquals(10L, updated.getId());
        assertEquals(200, updated.getQuantity());
        assertEquals("g", updated.getUnit());
        assertEquals("Nutella", updated.getName());   // everything else copied
    }

    @Test
    void deleteReturnsTheRemovedItem() {
        when(items.findByIdAndUser(11L, 1L)).thenReturn(Optional.of(rice()));

        PantryItem removed = service.delete(1L, 11L);

        assertEquals("Jasmine rice", removed.getName());
        verify(items).deleteById(11L);
    }

    @Test
    void anotherUsersItemIsNotFound() {
        // findByIdAndUser already filters by owner: the mock answers "no row".
        when(items.findByIdAndUser(10L, 1L)).thenReturn(Optional.empty());

        assertThrows(PantryItemNotFoundException.class, () -> service.delete(1L, 10L));
        assertThrows(PantryItemNotFoundException.class, () -> service.updateQuantity(1L, 10L, 1, "g"));
        verify(items, org.mockito.Mockito.never()).deleteById(any(Long.class));
    }
}