package com.pantryscan.model;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RestrictionTest {

    private static PantryItem item(String name, List<String> ingredients, Set<Allergen> declared) {
        return new PantryItem(name, null, ingredients, declared, NutritionFacts.empty(), 1, "count");
    }

    @Test
    void allergyIsHardAndCatchesDeclaredAllergen() {
        Restriction r = Restriction.allergy(Allergen.PEANUTS);
        PantryItem bar = item("Bar", List.of("Oats", "Honey"), Set.of(Allergen.PEANUTS));

        assertTrue(r.isHard());
        assertTrue(r.isViolatedBy(bar));
    }

    @Test
    void allergyCatchesHiddenKeyword() {
        Restriction r = Restriction.allergy(Allergen.MILK);
        PantryItem cookie = item("Cookie", List.of("Flour", "Whey powder"), Set.of());

        assertTrue(r.isViolatedBy(cookie));
    }

    @Test
    void veganRejectsMeatAndDairy() {
        Restriction vegan = Restriction.diet(DietType.VEGAN);

        assertTrue(vegan.isViolatedBy(item("Jerky", List.of("Beef", "Salt"), Set.of())));
        assertTrue(vegan.isViolatedBy(item("Yogurt", List.of("Milk", "Cultures"), Set.of(Allergen.MILK))));
        assertFalse(vegan.isViolatedBy(item("Beans", List.of("Black beans", "Water"), Set.of())));
    }

    @Test
    void pescatarianAllowsFishButNotMeat() {
        Restriction pesc = Restriction.diet(DietType.PESCATARIAN);

        assertFalse(pesc.isViolatedBy(item("Tuna", List.of("Tuna", "Water"), Set.of(Allergen.FISH))));
        assertTrue(pesc.isViolatedBy(item("Ham", List.of("Pork", "Salt"), Set.of())));
    }

    @Test
    void dislikeIsSoftAndCaseInsensitive() {
        Restriction r = Restriction.dislike("Cilantro");
        PantryItem salsa = item("Salsa", List.of("Tomato", "CILANTRO", "Lime"), Set.of());

        assertFalse(r.isHard());
        assertTrue(r.isViolatedBy(salsa));
    }

    @Test
    void equalRestrictionsCollapseInASet() {
        Set<Restriction> set = new HashSet<>();
        set.add(Restriction.allergy(Allergen.SOY));
        set.add(Restriction.allergy(Allergen.SOY));
        set.add(Restriction.dislike("Onion"));
        set.add(Restriction.dislike("onion "));

        assertEquals(2, set.size());
    }

    @Test
    void describesItself() {
        assertEquals("allergic to tree nuts", Restriction.allergy(Allergen.TREE_NUTS).describe());
        assertEquals("gluten free", Restriction.diet(DietType.GLUTEN_FREE).describe());
        assertEquals("dislikes onion", Restriction.dislike("Onion").describe());
    }

    @Test
    void kindAndValueRoundTrip() {
        for (Restriction r : java.util.List.of(
                Restriction.allergy(Allergen.TREE_NUTS),
                Restriction.diet(DietType.GLUTEN_FREE),
                Restriction.dislike("  Olives "))) {
            assertEquals(r, Restriction.of(r.kind(), r.value()));
        }
        assertEquals("olives", Restriction.dislike("  Olives ").value());
    }
}
