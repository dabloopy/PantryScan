package com.pantryscan.web.api;


/**
 * Error response for API endpoints.
 * Js will always read response.message without caring which endpoint failed:
 * 
 * {"status": 404, "message": "no profile with id 7"}
 * 
 * @param status  HTTP status code
 * @param message human-readable error message
 */
public record ApiError(int status, String message) {
}