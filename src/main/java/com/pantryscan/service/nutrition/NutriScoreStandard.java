package com.pantryscan.service.nutrition;

import com.pantryscan.model.Nutrient;
import com.pantryscan.model.NutritionFacts;

import java.util.Optional;

/*
 Nutri-Score, 2023 updated algorithm, general-foods category.
 Source: Santé publique France, "Nutri-Score Questions & Answers", Table 5/6.

 Not handled (would be separate rules): beverages, fats/oils/nuts/seeds, cheese.
 Everything OFF gives us for packaged pantry food falls under general foods.

 How it works:
   N = energy pts + sugars pts + saturated-fat pts + salt pts      (max 55)
   P = fibre pts + protein pts + fruit/veg/legumes pts            (max 17)
   score = N - P,  except when N >= 11: protein is NOT counted,
                   so score = N - fibre pts - fruit/veg pts
   grade: <=-1 A | 0-2 B | 3-10 C | 11-18 D | >=19 E
 */
public final class NutriScoreStandard implements ScoringStandard {

    // Each array lists thresholds; points = how many thresholds the value is
    // STRICTLY greater than. So energy 2252 kJ is > 335 ... > 2010 (6 values)
    // but not > 2345, giving 6 points.
    private static final double[] ENERGY_KJ = {335, 670, 1005, 1340, 1675, 2010, 2345, 2680, 3015, 3350};
    private static final double[] SATURATED_FAT_G = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
    private static final double[] SUGARS_G = {3.4, 6.8, 10, 14, 17, 20, 24, 27, 31, 34, 37, 41, 44, 48, 51};
    private static final double[] SALT_G = {0.2, 0.4, 0.6, 0.8, 1.0, 1.2, 1.4, 1.6, 1.8, 2.0,
                                            2.2, 2.4, 2.6, 2.8, 3.0, 3.2, 3.4, 3.6, 3.8, 4.0};
    private static final double[] FIBRE_G = {3.0, 4.1, 5.2, 6.3, 7.4};
    private static final double[] PROTEIN_G = {2.4, 4.8, 7.2, 9.6, 12, 14, 17};
    // Fruit/veg/legumes is not evenly stepped: >40 = 1, >60 = 2, >80 = 5.
    // Handled in its own method below rather than with the array helper.

    @Override
    public String name() {
        return "Nutri-Score 2023";
    }

    @Override
    public Optional<NutritionRating> score(NutritionFacts facts) {
        // The four negative components are required: without any one of them
        // we cannot say anything honest, so we say nothing.
        Optional<Double> energyKj = energyKj(facts);
        Optional<Double> salt = salt(facts);
        if (energyKj.isEmpty() || salt.isEmpty()
                || !facts.hasAll(Nutrient.SUGARS, Nutrient.SATURATED_FAT)) {
            return Optional.empty();
        }

        int n = points(energyKj.get(), ENERGY_KJ)
                + points(facts.get(Nutrient.SUGARS).get(), SUGARS_G)
                + points(facts.get(Nutrient.SATURATED_FAT).get(), SATURATED_FAT_G)
                + points(salt.get(), SALT_G);

        // Positive components: a missing value earns 0 points. That can only
        // make the grade WORSE, never better, so it's conservative, not a guess.
        int fibre = points(facts.get(Nutrient.FIBER).orElse(0.0), FIBRE_G);
        int protein = points(facts.get(Nutrient.PROTEIN).orElse(0.0), PROTEIN_G);
        int fruitVeg = fruitVegPoints(facts.get(Nutrient.FRUIT_VEG_NUTS_PERCENT).orElse(0.0));

        // The protein rule: a product heavy in negatives can't buy its way
        // back with protein (stops e.g. sugary protein bars scoring well).
        int score = n >= 11
                ? n - fibre - fruitVeg
                : n - fibre - fruitVeg - protein;

        return Optional.of(new NutritionRating(name(), score, grade(score)));
    }

    /**
     * Counts how many thresholds the given value exceeds.
     *
     * @param value The value to compare against the thresholds.
     * @param thresholds An array of threshold values.
     * @return The number of thresholds that the value exceeds.
     */
    private static int points(double value, double[] thresholds) {
        int pts = 0;
        for (double t : thresholds) {
            if (value > t) {
                pts++;
            }
        }
        return pts;
    }

    /**
     * Calculates the points for fruit/vegetable/nut content based on the percentage.
     *
     * @param percent The percentage of fruit/vegetable/nut content.
     * @return The points for fruit/vegetable/nut content.
     */
    private static int fruitVegPoints(double percent) {
        if (percent > 80) return 5;
        if (percent > 60) return 2;
        if (percent > 40) return 1;
        return 0;
    }

    /**
     * Determines the grade based on the score.
     *
     * @param score The score to evaluate.
     * @return The grade corresponding to the score.
     */
    private static char grade(int score) {
        if (score <= -1) return 'A';
        if (score <= 2) return 'B';
        if (score <= 10) return 'C';
        if (score <= 18) return 'D';
        return 'E';
    }

    // --- unit fallbacks: OFF usually gives both, but not always ---

    /** kJ if present, else kcal × 4.184, else empty. */
    private static Optional<Double> energyKj(NutritionFacts facts) {
        if (facts.has(Nutrient.ENERGY_KJ)) {
            return facts.get(Nutrient.ENERGY_KJ);
        }
        return facts.get(Nutrient.ENERGY_KCAL).map(kcal -> kcal * 4.184);
    }

    /** salt if present, else sodium × 2.5 (the FIC conversion), else empty. */
    private static Optional<Double> salt(NutritionFacts facts) {
        if (facts.has(Nutrient.SALT)) {
            return facts.get(Nutrient.SALT);
        }
        return facts.get(Nutrient.SODIUM).map(sodium -> sodium * 2.5);
    }
}