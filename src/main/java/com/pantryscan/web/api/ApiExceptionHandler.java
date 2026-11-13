package com.pantryscan.web.api;

import com.pantryscan.service.pantry.PantryItemNotFoundException;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.spoonacular.SpoonacularException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import com.pantryscan.service.agent.AgentException;


/**
 * Handles exceptions thrown by REST API endpoints and converts them to 
 * standardized JSON error responses (ApiError JSON).
 * 
 * @RestControllerAdvice = @ControllerAdvice + @ResponseBody: the methods 
 * below run when a matching exception escapes a controller, and whatever 
 * they return is written as JSON.
 * 
 * basePackageClasses scopes it to the web.api package ONLY. Without that 
 * it would be global
 * 
 * @ResponseStatus on the exception classes still works for the HTML side; 
 * here the handler wins because it is more specific.
 * 
 * @ExceptionHandler methods handle specific exceptions and return appropriate 
 * HTTP status codes and error messages.
 */
@RestControllerAdvice(basePackageClasses = ApiExceptionHandler.class)
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler({ProfileNotFoundException.class, PantryItemNotFoundException.class})
    public ResponseEntity<ApiError> notFound(RuntimeException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage());
    }

    // Bad input the model rejected (blank name, negative quantity, ...).
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> badRequest(IllegalArgumentException e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    // The agent is down or unreachable, so we can't fulfill the request.
    @ExceptionHandler(AgentException.class)
    public ResponseEntity<ApiError> agentUnavailable(AgentException e) {
        log.warn("agent call failed: {}", e.getMessage());
        return error(HttpStatus.BAD_GATEWAY, "agent is unavailable: " + e.getMessage());
    }

    // Spoonacular is down or unreachable, so we can't fulfill the request.
    @ExceptionHandler(SpoonacularException.class)
    public ResponseEntity<ApiError> recipesUnavailable(SpoonacularException e) {
        log.warn("Spoonacular call failed: {}", e.getMessage());
        return error(HttpStatus.BAD_GATEWAY, "recipe search is unavailable: " + e.getMessage());
    }

    // Anything else is a bug or an outage: log it, don't leak it.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("unhandled error in /api", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "unexpected error");
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), message));
    }
}