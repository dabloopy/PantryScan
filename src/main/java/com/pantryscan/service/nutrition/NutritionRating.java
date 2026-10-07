package com.pantryscan.service.nutrition;

/** One standard's verdict on one food. points is the raw score, grade the letter. */
public record NutritionRating(String standard, int points, char grade) {
    
}