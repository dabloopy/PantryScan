package com.pantryscan.model;

import java.util.List;

/*
    The 14 allergens the EU requires food labels to declare.
    This is a superset of the US "big nine", and it is the set Open Food Facts reports.
 */
public enum Allergen {
 // each constant carries the words that reveal the allergen inside an ingredient list.
    PEANUTS("peanut", "groundnut", "arachis"),
    TREE_NUTS("almond", "hazelnut", "walnut", "cashew", "pecan", "pistachio",
            "macadamia", "brazil nut", "pine nut"),
    MILK("milk", "whey", "casein", "caseinate", "lactose", "butter", "cream",
            "cheese", "yogurt", "yoghurt", "ghee"),
    EGGS("egg", "albumin", "albumen", "ovalbumin", "mayonnaise", "meringue"),
    FISH("fish", "anchovy", "cod", "salmon", "tuna", "haddock", "sardine",
            "worcestershire"),
    CRUSTACEANS("shrimp", "prawn", "crab", "lobster", "crayfish", "langoustine"),
    MOLLUSCS("mussel", "clam", "oyster", "scallop", "squid", "octopus", "snail"),
    SOY("soy", "soya", "soybean", "tofu", "edamame", "miso", "tempeh"),
    GLUTEN("wheat", "barley", "rye", "spelt", "kamut", "gluten", "semolina",
            "durum", "couscous", "bulgur", "malt"),
    SESAME("sesame", "tahini"),
    MUSTARD("mustard"),
    CELERY("celery", "celeriac"),
    LUPIN("lupin", "lupine"),
    SULPHITES("sulphite", "sulfite", "sulphur dioxide", "sulfur dioxide");

    // Immutable once constructed
    private final List<String> keywords;

    /*
        Enum constructors are implicitly private
        each constant above calls this once
     */
    Allergen(String... keywords) {
        this.keywords = List.of(keywords);
    }

    public List<String> keywords() {
        return keywords;
    }

    /*
        Case-insensitive substring search:
        Does any keyword for this allergen appear in the given text?
     */
    public boolean appearsIn(String ingredientText) {
        if (ingredientText == null) {
            return false;
        }
        String text = ingredientText.toLowerCase();
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
}