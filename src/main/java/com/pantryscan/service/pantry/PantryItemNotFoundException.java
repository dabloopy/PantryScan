package com.pantryscan.service.pantry;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/*
 Thrown when an item id has no row in THIS profile's pantry.
 Same whether the item doesn't exist or belongs to someone else: we never
 confirm another user's ids. @ResponseStatus turns it into a 404 page.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class PantryItemNotFoundException extends RuntimeException {

    private final long profileId;
    private final long itemId;

    public PantryItemNotFoundException(long profileId, long itemId) {
        super("no item " + itemId + " in pantry " + profileId);
        this.profileId = profileId;
        this.itemId = itemId;
    }

    public long getProfileId() {
        return profileId;
    }

    public long getItemId() {
        return itemId;
    }
}