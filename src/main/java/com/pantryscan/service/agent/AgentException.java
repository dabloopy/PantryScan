package com.pantryscan.service.agent;

/*
The model couldn't answer: missing or rejected key, rate limit, outage, or
a recording that isn't there. Not the user's fault — the API maps this to 502,
the same treatment as SpoonacularException.
*/
public class AgentException extends RuntimeException {

    public AgentException(String message) {
        super(message);
    }

    public AgentException(String message, Throwable cause) {
        super(message, cause);
    }
}