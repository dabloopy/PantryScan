package com.pantryscan.model;

import java.util.List;
import java.util.Optional;

/*
    The 14 allergens the EU requires food labels to declare.
    This is a superset of the US "big nine", and it is the set Open Food Facts reports.

    Each constant carries three word lists (see IngredientMatcher for how they're used):
      keywords     -> words that reveal the allergen inside an ingredient list,
                      including foods that are made from it ("soy sauce" -> gluten,
                      "worcestershire" -> fish, "parmesan" -> milk)
      falseFriends -> phrases that contain a keyword but aren't the allergen
                      ("eggplant", "coconut milk", "buckwheat")
      freeFrom     -> "<word>-free" means the ingredient does NOT contain it

    Recipes from the AI name dishes and products, not raw allergens, so the
    keyword lists lean towards catching too much. When in doubt, add the keyword.
 */
public enum Allergen {
    PEANUTS(
            List.of("peanut", "groundnut", "arachis", "monkey nut", "satay"),
            List.of(),
            List.of("peanut")),
    TREE_NUTS(
            List.of("almond", "hazelnut", "walnut", "cashew", "pecan", "pistachio",
                    "macadamia", "brazil nut", "pine nut", "chestnut", "nuts",
                    "nut butter", "nut milk", "praline", "marzipan", "gianduja",
                    "frangipane", "pesto"),
            // "nuts" would otherwise fire on all of these
            List.of("peanuts", "coconuts", "doughnuts", "donuts", "butternuts",
                    "water chestnut", "nutmeg"),
            List.of("nut", "tree nut")),
    MILK(
            List.of("milk", "whey", "casein", "caseinate", "lactose", "lactalbumin",
                    "butter", "cream", "cheese", "yogurt", "yoghurt", "ghee", "curd",
                    "kefir", "dairy", "paneer", "ricotta", "mozzarella", "parmesan",
                    "parmigiano", "pecorino", "cheddar", "feta", "mascarpone", "brie",
                    "gouda", "custard", "creme fraiche", "half-and-half", "skyr", "quark"),
            List.of("coconut milk", "coconut cream", "oat milk", "almond milk", "soy milk",
                    "soya milk", "rice milk", "cashew milk", "hemp milk", "pea milk",
                    "nut milk", "peanut butter", "cocoa butter", "cacao butter",
                    "shea butter", "nut butter", "almond butter", "cashew butter",
                    "apple butter", "sunflower butter", "seed butter", "butternut",
                    "butter bean", "butterhead", "butter lettuce", "butterfl",
                    "creamy peanut butter", "cream of tartar", "milk thistle", "bean curd",
                    "coconut yogurt", "coconut yoghurt", "soy yogurt", "oat yogurt",
                    "vegan butter", "vegan cheese", "vegan cream"),
            List.of("dairy", "milk")),
    EGGS(
            List.of("egg", "albumin", "albumen", "ovalbumin", "lysozyme", "mayonnaise",
                    "mayo", "meringue", "aioli"),
            List.of("eggplant", "veggie", "reggiano", "vegan mayo"),
            List.of("egg")),
    FISH(
            List.of("fish", "anchovy", "anchovies", "cod", "salmon", "tuna", "haddock",
                    "sardine", "herring", "mackerel", "trout", "tilapia", "halibut",
                    "pollock", "snapper", "bonito", "dashi", "surimi", "worcestershire",
                    "caesar"),
            // shellfish are their own allergens, not fish
            List.of("shellfish", "crawfish", "crayfish", "cuttlefish", "jellyfish"),
            List.of("fish")),
    CRUSTACEANS(
            List.of("shrimp", "prawn", "crab", "lobster", "crayfish", "crawfish",
                    "langoustine", "krill", "scampi", "shellfish"),
            List.of("crab apple", "crabapple"),
            List.of("shellfish", "crustacean")),
    MOLLUSCS(
            List.of("mussel", "clam", "oyster", "scallop", "squid", "octopus", "snail",
                    "calamari", "escargot", "cuttlefish", "abalone", "whelk", "shellfish"),
            List.of("oyster mushroom", "oyster cracker"),
            List.of("shellfish", "mollusc")),
    SOY(
            List.of("soy", "soya", "tofu", "edamame", "miso", "tempeh", "tamari",
                    "natto", "shoyu", "bean curd"),
            List.of(),
            List.of("soy", "soya")),
    GLUTEN(
            List.of("wheat", "barley", "rye", "spelt", "kamut", "gluten", "semolina",
                    "durum", "couscous", "bulgur", "malt", "triticale", "farro",
                    "einkorn", "emmer", "seitan", "flour", "bread", "dough", "panko",
                    "pasta", "spaghetti", "noodle", "macaroni", "lasagna", "lasagne",
                    "fettuccine", "linguine", "penne", "ravioli", "tortellini", "gnocchi",
                    "orzo", "ramen", "udon", "cracker", "biscuit", "crouton", "pita",
                    "bagel", "matzo", "cake", "cookie", "pastry", "dumpling", "wonton",
                    "beer", "soy sauce", "brewer's yeast", "graham"),
            List.of("buckwheat", "rice flour", "corn flour", "cornflour", "almond flour",
                    "coconut flour", "chickpea flour", "tapioca flour", "potato flour",
                    "cassava flour", "sorghum flour", "rice noodle", "rice cracker",
                    "rice cake", "breadfruit", "root beer", "ginger beer",
                    "maltodextrin", "maltose", "maltitol", "fryer", "dryer",
                    "pitaya", "pitahaya"),
            // NOT "wheat": wheat-free can still contain barley or rye
            List.of("gluten")),
    SESAME(
            List.of("sesame", "tahini", "benne", "gomasio", "halva", "halvah"),
            List.of(),
            List.of("sesame")),
    MUSTARD(
            List.of("mustard"),
            List.of(),
            List.of("mustard")),
    CELERY(
            List.of("celery", "celeriac"),
            List.of(),
            List.of("celery")),
    LUPIN(
            List.of("lupin", "lupine"),
            List.of(),
            List.of("lupin")),
    SULPHITES(
            List.of("sulphite", "sulfite", "sulphur dioxide", "sulfur dioxide",
                    "e220", "e221", "e222", "e223", "e224", "e225", "e226", "e227",
                    "e228", "wine"),
            List.of(),
            List.of("sulphite", "sulfite"));

    // Immutable once constructed
    private final IngredientMatcher matcher;

    /*
        Enum constructors are implicitly private
        each constant above calls this once
     */
    Allergen(List<String> keywords, List<String> falseFriends, List<String> freeFrom) {
        this.matcher = new IngredientMatcher(keywords, falseFriends, freeFrom);
    }

    public List<String> keywords() {
        return matcher.terms();
    }

    // "TREE_NUTS" -> "tree nuts", for messages
    public String displayName() {
        return name().toLowerCase().replace('_', ' ');
    }

    /*
        Which keyword for this allergen appears in the text, if any?
        Case- and accent-insensitive; false friends and "X-free" are ignored.
     */
    public Optional<String> findIn(String ingredientText) {
        return matcher.findIn(ingredientText);
    }

    public boolean appearsIn(String ingredientText) {
        return findIn(ingredientText).isPresent();
    }
}
