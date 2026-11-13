package com.pantryscan.web.api;

import com.pantryscan.service.recipe.RecipeNotFoundException;
import com.pantryscan.service.spoonacular.SpoonacularException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Recipe-specific errors, kept out of ApiExceptionHandler so that file stays
 * untouched. Same ApiError JSON shape.
 * <p>
 * assignableTypes scopes this to RecipeApiController only.
 * <p>
 * HIGHEST_PRECEDENCE matters: ApiExceptionHandler has a catch-all
 * Exception handler, and if it were asked first a Spoonacular outage would
 * come back as 500 "unexpected error". Anything not handled here (unknown
 * profile, bad input) still falls through to ApiExceptionHandler.
 */
@RestControllerAdvice(assignableTypes = RecipeApiController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RecipeApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(RecipeApiExceptionHandler.class);

    @ExceptionHandler(RecipeNotFoundException.class)
    public ResponseEntity<ApiError> notFound(RecipeNotFoundException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage());
    }

    // /api/recipes/abc or profileId=abc: every id here is a number, so say so
    // (otherwise ApiExceptionHandler's catch-all answers 500).
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> notANumber(MethodArgumentTypeMismatchException e) {
        return error(HttpStatus.BAD_REQUEST, e.getName() + " must be a number");
    }

    // Upstream failed, not us and not the user: 502 Bad Gateway.
    @ExceptionHandler(SpoonacularException.class)
    public ResponseEntity<ApiError> upstream(SpoonacularException e) {
        log.warn("Spoonacular call failed: {}", e.getMessage(), e);
        return error(HttpStatus.BAD_GATEWAY, "recipe search is unavailable: " + e.getMessage());
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), message));
    }
}