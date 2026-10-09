package com.pantryscan.service.safety;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.NutritionFacts;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Recipe;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.model.Violation;
import com.pantryscan.model.Violation.Reason;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsMapper;
import com.pantryscan.service.openfoodfacts.OpenFoodFactsResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/*
 The safety gate. Grouped by the "done when" list:
   1. pass/fail + names the problem ingredient
   2. allergens, vegetarian/vegan/gluten-free, dislikes
   3. tricky cases: "may contain traces", allergens buried in ingredient text,
      products with no allergen info
 plus false alarms we must NOT raise (eggplant isn't egg).
 */
class SafetyCheckerTest {

    private final SafetyChecker checker = new SafetyChecker();

    // =====================================================================
    // 1. Pass / fail, and naming the problem
    // =====================================================================

    @Test
    void safeRecipePasses() {
        SafetyVerdict v = checker.check(
                recipe("rice", "black beans", "onion", "olive oil", "salt"),
                profile(Restriction.allergy(Allergen.PEANUTS), Restriction.diet(DietType.VEGAN)));

        assertPasses(v);
        assertTrue(v.problemIngredients().isEmpty());
    }

    @Test
    void failingRecipeNamesTheIngredient() {
        SafetyVerdict v = checker.check(
                recipe("rice noodles", "2 tbsp peanut butter", "lime"),
                profile(Restriction.allergy(Allergen.PEANUTS)));

        assertFalse(v.passed());
        assertEquals(Set.of("2 tbsp peanut butter"), v.problemIngredients());
        Violation problem = v.problems().get(0);
        assertEquals(Reason.INGREDIENT, problem.reason());
        assertTrue(problem.message().contains("peanut"), problem.message());
        assertTrue(problem.message().contains("allergic to peanuts"), problem.message());
    }

    @Test
    void reportsEveryProblemNotJustTheFirst() {
        SafetyVerdict v = checker.check(
                recipe("spaghetti", "parmesan", "bacon", "black pepper"),
                profile(Restriction.diet(DietType.VEGETARIAN), Restriction.diet(DietType.GLUTEN_FREE),
                        Restriction.allergy(Allergen.MILK)));

        assertFalse(v.passed());
        // recipe order, no repeats
        assertEquals(List.of("spaghetti", "parmesan", "bacon"), List.copyOf(v.problemIngredients()));
    }

    @Test
    void sameInputGivesSameVerdictText() {
        UserProfile p = profile(Restriction.allergy(Allergen.MILK), Restriction.diet(DietType.VEGAN),
                Restriction.allergy(Allergen.EGGS), Restriction.diet(DietType.GLUTEN_FREE));
        Recipe r = recipe("butter", "eggs", "flour");

        assertEquals(checker.check(r, p).summary(), checker.check(r, p).summary());
    }

    @Test
    void recipeTagsAreNotTrusted() {
        // The AI says vegan. Honey says otherwise.
        Recipe r = new Recipe("Vegan granola", List.of("oats", "honey", "almonds"),
                List.of("bake"), Set.of("vegan"));

        SafetyVerdict v = checker.check(r, profile(Restriction.diet(DietType.VEGAN)));

        assertFails(v, "honey", Reason.INGREDIENT);
    }

    @Test
    void emptyProfilePassesAnything() {
        assertPasses(checker.check(recipe("peanuts", "shrimp", "bacon"), new UserProfile("Sam")));
    }

    // =====================================================================
    // 2. Allergens, diets, dislikes
    // =====================================================================

    @Test
    void eachAllergyCatchesItsAllergen() {
        Object[][] cases = {
                {Allergen.PEANUTS, "roasted peanuts"},
                {Allergen.TREE_NUTS, "chopped walnuts"},
                {Allergen.MILK, "whole milk"},
                {Allergen.EGGS, "2 large eggs"},
                {Allergen.FISH, "salmon fillet"},
                {Allergen.CRUSTACEANS, "shrimp"},
                {Allergen.MOLLUSCS, "mussels"},
                {Allergen.SOY, "firm tofu"},
                {Allergen.GLUTEN, "whole wheat flour"},
                {Allergen.SESAME, "tahini"},
                {Allergen.MUSTARD, "dijon mustard"},
                {Allergen.CELERY, "celery stalks"},
                {Allergen.LUPIN, "lupin flour"},
                {Allergen.SULPHITES, "dried apricots (sulphites)"},
        };
        for (Object[] c : cases) {
            Allergen allergen = (Allergen) c[0];
            String ingredient = (String) c[1];
            SafetyVerdict v = checker.check(recipe("water", ingredient),
                    profile(Restriction.allergy(allergen)));
            assertFails(v, ingredient, Reason.INGREDIENT);
        }
    }

    @Test
    void veganRulesOutMeatDairyEggsFishAndHoney() {
        UserProfile vegan = profile(Restriction.diet(DietType.VEGAN));
        for (String ingredient : List.of("chicken thighs", "butter", "egg yolk", "anchovies",
                "shrimp", "honey", "gelatin", "beef stock")) {
            assertFails(checker.check(recipe("rice", ingredient), vegan), ingredient, Reason.INGREDIENT);
        }
        assertPasses(checker.check(recipe("chickpeas", "coconut milk", "spinach", "rice"), vegan));
    }

    @Test
    void vegetarianAllowsDairyAndEggsButNotMeatOrFish() {
        UserProfile veggie = profile(Restriction.diet(DietType.VEGETARIAN));

        assertPasses(checker.check(recipe("eggs", "cheddar", "milk", "honey"), veggie));
        assertFails(checker.check(recipe("eggs", "ham"), veggie), "ham", Reason.INGREDIENT);
        assertFails(checker.check(recipe("rice", "tuna"), veggie), "tuna", Reason.INGREDIENT);
        assertFails(checker.check(recipe("rice", "oyster sauce"), veggie), "oyster sauce", Reason.INGREDIENT);
    }

    @Test
    void pescatarianAllowsFishButNotMeat() {
        UserProfile pesc = profile(Restriction.diet(DietType.PESCATARIAN));

        assertPasses(checker.check(recipe("salmon", "prawns", "lemon"), pesc));
        assertFails(checker.check(recipe("salmon", "chorizo"), pesc), "chorizo", Reason.INGREDIENT);
    }

    @Test
    void glutenFreeRulesOutGrainsAndThingsMadeFromThem() {
        UserProfile gf = profile(Restriction.diet(DietType.GLUTEN_FREE));
        for (String ingredient : List.of("barley", "rye bread", "couscous", "panko breadcrumbs",
                "penne", "beer", "soy sauce", "all-purpose flour")) {
            assertFails(checker.check(recipe("water", ingredient), gf), ingredient, Reason.INGREDIENT);
        }
        assertPasses(checker.check(recipe("rice", "corn tortillas", "potatoes", "quinoa"), gf));
    }

    @Test
    void dislikeIsAWarningNotAFailure() {
        SafetyVerdict v = checker.check(recipe("tomato", "fresh Cilantro", "lime"),
                profile(Restriction.dislike("cilantro")));

        assertPasses(v);
        assertEquals(Set.of("fresh cilantro"), v.dislikedIngredients());   // Recipe lower-cases lines
        assertEquals(Reason.DISLIKED, v.warnings().get(0).reason());
    }

    @Test
    void dislikeDoesNotHideARealProblem() {
        SafetyVerdict v = checker.check(recipe("peanuts", "cilantro"),
                profile(Restriction.dislike("cilantro"), Restriction.allergy(Allergen.PEANUTS)));

        assertFalse(v.passed());
        assertEquals(Set.of("peanuts"), v.problemIngredients());
        assertEquals(Set.of("cilantro"), v.dislikedIngredients());
    }

    // =====================================================================
    // 3a. Tricky: allergens buried in the ingredient text
    // =====================================================================

    @Test
    void findsAllergensHiddenInsideOtherFoods() {
        Object[][] cases = {
                // ingredient line                         allergen it hides
                {"1 tbsp worcestershire sauce",            Allergen.FISH},
                {"caesar dressing",                         Allergen.FISH},
                {"parmigiano-reggiano",                     Allergen.MILK},
                {"ghee",                                    Allergen.MILK},
                {"store-bought pesto",                      Allergen.TREE_NUTS},
                {"marzipan",                                Allergen.TREE_NUTS},
                {"soy sauce",                               Allergen.GLUTEN},
                {"malt vinegar",                            Allergen.GLUTEN},
                {"mayonnaise",                              Allergen.EGGS},
                {"miso paste",                              Allergen.SOY},
                {"satay sauce",                             Allergen.PEANUTS},
                {"crème fraîche",                           Allergen.MILK},   // accents
                {"BUTTERMILK",                              Allergen.MILK},   // compound word
        };
        for (Object[] c : cases) {
            String ingredient = (String) c[0];
            Allergen allergen = (Allergen) c[1];
            // Recipe stores lines lower-cased
            assertFails(checker.check(recipe("water", ingredient), profile(Restriction.allergy(allergen))),
                    ingredient.toLowerCase(), Reason.INGREDIENT);
        }
    }

    @Test
    void findsAllergenBuriedInAProductsIngredientText() {
        // Not declared anywhere -- only the label text gives it away.
        PantryItem crackers = product("Crackers",
                List.of("Enriched flour", "Palm oil", "Emulsifier: lecithins (soya)", "Salt"),
                Set.of(), Set.of());

        SafetyVerdict v = checker.check(crackers, profile(Restriction.allergy(Allergen.SOY)));

        assertFails(v, "Crackers", Reason.INGREDIENT);
        assertTrue(v.problems().get(0).detail().contains("soya"), v.problems().get(0).detail());
    }

    @Test
    void recipeLineThatLooksSafeFailsOnThePantryProductBehindIt() {
        // The word "nutella" says nothing about milk; the label in the pantry does.
        PantryItem nutella = offProduct("nutella.json");
        Recipe toast = recipe("sliced banana", "nutella");
        UserProfile milkAllergy = profile(Restriction.allergy(Allergen.MILK));

        assertPasses(checker.check(toast, milkAllergy));                 // recipe text alone
        SafetyVerdict v = checker.check(toast, milkAllergy, List.of(nutella));

        assertFails(v, "Nutella", Reason.DECLARED);
    }

    // =====================================================================
    // 3b. Tricky: "may contain traces"
    // =====================================================================

    @Test
    void allergyFailsOnDeclaredTraces() {
        PantryItem bar = offProduct("may-contain.json");   // traces_tags: peanuts, nuts

        SafetyVerdict v = checker.check(bar, profile(Restriction.allergy(Allergen.PEANUTS)));

        assertFails(v, "Oat & Raisin Cereal Bar", Reason.MAY_CONTAIN);
    }

    @Test
    void allergyFailsOnTracesTagEvenWhenTheTextSaysNothing() {
        // OFF often has traces_tags without the warning in ingredients_text.
        PantryItem crisps = product("Crisps", List.of("Potatoes", "Sunflower oil", "Salt"),
                Set.of(), Set.of(Allergen.SESAME));

        assertFails(checker.check(crisps, profile(Restriction.allergy(Allergen.SESAME))),
                "Crisps", Reason.MAY_CONTAIN);
    }

    @Test
    void allergyFailsOnMayContainWrittenInTheIngredientText() {
        // No traces tags at all -- the warning is only in the text.
        PantryItem choc = product("Dark chocolate",
                List.of("Cocoa mass", "Sugar", "Cocoa butter", "May contain traces of milk and hazelnuts"),
                Set.of(), Set.of());

        assertFails(checker.check(choc, profile(Restriction.allergy(Allergen.MILK))),
                "Dark chocolate", Reason.MAY_CONTAIN);
        assertFails(checker.check(choc, profile(Restriction.allergy(Allergen.TREE_NUTS))),
                "Dark chocolate", Reason.MAY_CONTAIN);
    }

    @Test
    void facilityWarningCountsAsMayContain() {
        PantryItem granola = product("Granola",
                List.of("Oats", "Sugar", "Made in a facility that also processes peanuts"),
                Set.of(), Set.of());

        assertFails(checker.check(granola, profile(Restriction.allergy(Allergen.PEANUTS))),
                "Granola", Reason.MAY_CONTAIN);
    }

    @Test
    void veganIgnoresMayContainButNotRealIngredients() {
        PantryItem choc = product("Dark chocolate",
                List.of("Cocoa mass", "Sugar", "Cocoa butter", "May contain milk"),
                Set.of(), Set.of(Allergen.MILK));

        // "may contain milk" is cross-contamination: fine for a vegan...
        assertPasses(checker.check(choc, profile(Restriction.diet(DietType.VEGAN))));
        // ...but not for someone allergic, or dairy-free
        assertFails(checker.check(choc, profile(Restriction.allergy(Allergen.MILK))),
                "Dark chocolate", Reason.MAY_CONTAIN);
        assertFails(checker.check(choc, profile(Restriction.diet(DietType.DAIRY_FREE))),
                "Dark chocolate", Reason.MAY_CONTAIN);
    }

    @Test
    void glutenFreeFailsOnMayContainWheat() {
        PantryItem oats = product("Rolled oats", List.of("Oats", "May contain wheat"), Set.of(), Set.of());

        assertFails(checker.check(oats, profile(Restriction.diet(DietType.GLUTEN_FREE))),
                "Rolled oats", Reason.MAY_CONTAIN);
    }

    @Test
    void mayContainOtherAllergenDoesNotFailAnUnrelatedAllergy() {
        PantryItem bar = offProduct("may-contain.json");   // may contain peanuts, nuts

        assertPasses(checker.check(bar, profile(Restriction.allergy(Allergen.MILK))));
    }

    // =====================================================================
    // 3c. Tricky: products with no allergen info at all
    // =====================================================================

    @Test
    void productWithNoInfoFailsEveryHardRule() {
        PantryItem cookies = offProduct("no-allergen-info.json");   // name + calories, nothing else

        for (Restriction rule : List.of(Restriction.allergy(Allergen.PEANUTS),
                Restriction.diet(DietType.VEGAN), Restriction.diet(DietType.GLUTEN_FREE))) {
            SafetyVerdict v = checker.check(cookies, profile(rule));
            assertFails(v, "Chocolate Chip Cookies", Reason.NO_INFO);
        }
    }

    @Test
    void productWithNoInfoIsFineIfYouOnlyHaveDislikes() {
        PantryItem cookies = offProduct("no-allergen-info.json");

        assertPasses(checker.check(cookies, profile(Restriction.dislike("raisins"))));
    }

    @Test
    void declaredAllergensWithoutAnIngredientListAreNotEnough() {
        // OFF says "contains milk" but has no ingredient text. That doesn't
        // prove there are no peanuts.
        PantryItem mystery = product("Mystery bar", List.of(), Set.of(Allergen.MILK), Set.of());

        assertFails(checker.check(mystery, profile(Restriction.allergy(Allergen.MILK))),
                "Mystery bar", Reason.DECLARED);
        assertFails(checker.check(mystery, profile(Restriction.allergy(Allergen.PEANUTS))),
                "Mystery bar", Reason.NO_INFO);
    }

    @Test
    void noAllergenTagsButCleanIngredientTextPasses() {
        // allergens_tags empty, but we can read the ingredients ourselves.
        PantryItem rice = product("Basmati rice", List.of("Basmati rice"), Set.of(), Set.of());

        assertPasses(checker.check(rice, profile(Restriction.allergy(Allergen.PEANUTS),
                Restriction.diet(DietType.VEGAN), Restriction.diet(DietType.GLUTEN_FREE))));
    }

    @Test
    void recipeFailsWhenItUsesAPantryProductWeKnowNothingAbout() {
        PantryItem cookies = offProduct("no-allergen-info.json");
        Recipe r = recipe("vanilla ice cream", "chocolate chip cookies");

        SafetyVerdict v = checker.check(r, profile(Restriction.allergy(Allergen.PEANUTS)), List.of(cookies));

        assertFails(v, "Chocolate Chip Cookies", Reason.NO_INFO);
    }

    @Test
    void kosherAndHalalAreNotCheckableYet() {
        // Known gap: needs certification data. Documented so it isn't a surprise.
        assertPasses(checker.check(recipe("pork belly"), profile(Restriction.diet(DietType.HALAL))));
    }

    // =====================================================================
    // False alarms we must NOT raise
    // =====================================================================

    @Test
    void lookalikeWordsDoNotTriggerAllergies() {
        Object[][] cases = {
                {"eggplant",                    Allergen.EGGS},
                {"veggie stock",                Allergen.EGGS},
                {"parmigiano-reggiano",         Allergen.EGGS},
                {"butternut squash",            Allergen.MILK},
                {"coconut milk",                Allergen.MILK},
                {"oat milk",                    Allergen.MILK},
                {"cocoa butter",                Allergen.MILK},
                {"creamy peanut butter",        Allergen.MILK},
                {"cream of tartar",             Allergen.MILK},
                {"buckwheat groats",            Allergen.GLUTEN},
                {"rice flour",                  Allergen.GLUTEN},
                {"gluten-free pasta",           Allergen.GLUTEN},
                {"1 whole fryer chicken",       Allergen.GLUTEN},
                {"coconut flakes",              Allergen.TREE_NUTS},
                {"ground nutmeg",               Allergen.TREE_NUTS},
                {"water chestnuts",             Allergen.TREE_NUTS},
                {"roasted peanuts",             Allergen.TREE_NUTS},
                {"oyster mushrooms",            Allergen.MOLLUSCS},
                {"crab apples",                 Allergen.CRUSTACEANS},
                {"shellfish stock",             Allergen.FISH},
                {"dairy-free cheese",           Allergen.MILK},
                {"egg-free mayo",               Allergen.EGGS},
        };
        for (Object[] c : cases) {
            String ingredient = (String) c[0];
            Allergen allergen = (Allergen) c[1];
            SafetyVerdict v = checker.check(recipe(ingredient), profile(Restriction.allergy(allergen)));
            assertTrue(v.passed(), ingredient + " should not trigger " + allergen + ": " + v.summary());
        }
    }

    @Test
    void lookalikeWordsDoNotTriggerDiets() {
        UserProfile vegetarian = profile(Restriction.diet(DietType.VEGETARIAN));
        for (String ingredient : List.of("graham crackers", "collard greens", "chamomile tea",
                "beefsteak tomato", "goat cheese", "honeydew melon", "chickpeas", "vegan sausage")) {
            SafetyVerdict v = checker.check(recipe(ingredient), vegetarian);
            assertTrue(v.passed(), ingredient + " should be vegetarian: " + v.summary());
        }
        assertPasses(checker.check(recipe("honeydew melon"), profile(Restriction.diet(DietType.VEGAN))));
    }

    @Test
    void wheatFreeIsNotGlutenFree() {
        // wheat-free can still be barley or rye
        assertFails(checker.check(recipe("wheat-free pasta"), profile(Restriction.diet(DietType.GLUTEN_FREE))),
                "wheat-free pasta", Reason.INGREDIENT);
    }

    @Test
    void buckwheatNoodlesStillFailGlutenFree() {
        // buckwheat itself is fine, but soba noodles are usually part wheat
        assertFails(checker.check(recipe("buckwheat noodles"), profile(Restriction.diet(DietType.GLUTEN_FREE))),
                "buckwheat noodles", Reason.INGREDIENT);
    }

    // =====================================================================
    // helpers
    // =====================================================================

    private static UserProfile profile(Restriction... rules) {
        UserProfile p = new UserProfile("Test user");
        for (Restriction r : rules) {
            p.add(r);
        }
        return p;
    }

    private static Recipe recipe(String... ingredients) {
        return new Recipe("Test recipe", List.of(ingredients), List.of("Cook it."), Set.of());
    }

    private static PantryItem product(String name, List<String> ingredients,
                                      Set<Allergen> declared, Set<Allergen> traces) {
        return PantryItem.builder(name).ingredients(ingredients).allergens(declared).traces(traces)
                .nutrition(NutritionFacts.empty()).quantity(1, "count").build();
    }

    // A product exactly as the Open Food Facts mapper would build it from a saved response.
    private static PantryItem offProduct(String fixture) {
        try (InputStream in = SafetyCheckerTest.class.getResourceAsStream("/openfoodfacts/" + fixture)) {
            OpenFoodFactsResponse response = new ObjectMapper().readValue(in, OpenFoodFactsResponse.class);
            return OpenFoodFactsMapper.toPantryItem("test", response.product());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertPasses(SafetyVerdict v) {
        assertTrue(v.passed(), "expected PASS but got " + v.summary());
    }

    // Fails, names this ingredient, and for this reason.
    private static void assertFails(SafetyVerdict v, String ingredient, Reason reason) {
        assertFalse(v.passed(), "expected FAIL for '" + ingredient + "' but got PASS");
        assertTrue(v.problemIngredients().contains(ingredient),
                "expected '" + ingredient + "' to be named, got " + v.problemIngredients());
        assertTrue(v.problems().stream().anyMatch(p -> p.food().equals(ingredient) && p.reason() == reason),
                "expected " + reason + " for '" + ingredient + "', got:\n" + v.summary());
    }
}
