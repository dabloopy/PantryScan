package com.pantryscan.service.profile;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/*
 Thrown when a profile id has no row, does not exist.
 so the web layer can map it to a 404 page without catching anything else.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ProfileNotFoundException extends RuntimeException {

    private final long id;

    public ProfileNotFoundException(long id) {
        super("no profile with id " + id);
        this.id = id;
    }

    public long getId() {
        return id;
    }
}
