package com.pantryscan.service.recipe;

public class RecipeNotFoundException extends RuntimeException {

    public RecipeNotFoundException(long id) {
        super("no recipe with id " + id);
    }
}