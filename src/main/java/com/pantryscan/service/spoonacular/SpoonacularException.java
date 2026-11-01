package com.pantryscan.service.spoonacular;

/*
 Spoonacular couldn't answer: no API key, bad key, daily quota used up,
 or the service is down. Not the user's fault, so the API returns 502.
 */
public class SpoonacularException extends RuntimeException {

    public SpoonacularException(String message) {
        super(message);
    }

    public SpoonacularException(String message, Throwable cause) {
        super(message, cause);
    }
}