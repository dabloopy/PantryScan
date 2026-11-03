package com.pantryscan.service.spoonacular;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/*
 Our profile → Spoonacular's filter names. These strings are what
 Spoonacular expects, so a typo here silently stops filtering.
 */
class SpoonacularFiltersTest {

    private static UserProfile profile(Restriction... restrictions) {
        UserProfile p = new UserProfile("Test");
        for (Restriction r : restrictions) {
            p.add(r);
        }
        return p;
    }

    @Test
    void emptyProfileHasNoFilters() {
        assertEquals(SpoonacularFilters.none(), SpoonacularFilters.from(profile()));
    }

    @Test
    void allergensBecomeIntolerances() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.allergy(Allergen.MILK),
                Restriction.allergy(Allergen.PEANUTS),
                Restriction.allergy(Allergen.TREE_NUTS),
                Restriction.allergy(Allergen.EGGS),
                Restriction.allergy(Allergen.FISH),
                Restriction.allergy(Allergen.SOY),
                Restriction.allergy(Allergen.GLUTEN),
                Restriction.allergy(Allergen.SESAME),
                Restriction.allergy(Allergen.SULPHITES)));

        // sorted, so the URL is the same every time
        assertEquals(List.of("dairy", "egg", "gluten", "peanut", "seafood", "sesame", "soy", "sulfite", "tree nut"),
                f.intolerances());
        assertTrue(f.excludeIngredients().isEmpty());
    }

    @Test
    void crustaceansAndMolluscsShareShellfish() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.allergy(Allergen.CRUSTACEANS),
                Restriction.allergy(Allergen.MOLLUSCS)));

        assertEquals(List.of("shellfish"), f.intolerances());
    }

    /** Spoonacular has no intolerance for these, so exclude them by name. */
    @Test
    void unmappedAllergensAreExcludedByName() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.allergy(Allergen.MUSTARD),
                Restriction.allergy(Allergen.CELERY),
                Restriction.allergy(Allergen.LUPIN)));

        assertTrue(f.intolerances().isEmpty());
        assertEquals(List.of("celery", "lupin", "mustard"), f.excludeIngredients());
    }

    @Test
    void dietsUseSpoonacularNames() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.diet(DietType.VEGETARIAN),
                Restriction.diet(DietType.PESCATARIAN),
                Restriction.diet(DietType.GLUTEN_FREE),
                Restriction.diet(DietType.VEGAN)));

        assertEquals(List.of("gluten free", "pescetarian", "vegan", "vegetarian"), f.diets());
    }

    @Test
    void dairyAndNutFreeBecomeIntolerances() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.diet(DietType.DAIRY_FREE),
                Restriction.diet(DietType.NUT_FREE)));

        assertTrue(f.diets().isEmpty());
        assertEquals(List.of("dairy", "peanut", "tree nut"), f.intolerances());
    }

    /** Same allergen from a diet and an allergy is sent once. */
    @Test
    void overlappingRestrictionsAreNotDuplicated() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.diet(DietType.DAIRY_FREE),
                Restriction.allergy(Allergen.MILK)));

        assertEquals(List.of("dairy"), f.intolerances());
    }

    @Test
    void kosherAndHalalAreNotSent() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(
                Restriction.diet(DietType.KOSHER),
                Restriction.diet(DietType.HALAL)));

        assertEquals(SpoonacularFilters.none(), f);
    }

    /** Dislikes are soft: ranked lower later, never filtered out here. */
    @Test
    void dislikesAreNotSent() {
        SpoonacularFilters f = SpoonacularFilters.from(profile(Restriction.dislike("cilantro")));

        assertEquals(SpoonacularFilters.none(), f);
    }
}