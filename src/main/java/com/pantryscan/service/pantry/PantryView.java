package com.pantryscan.service.pantry;

import com.pantryscan.model.UserProfile;

import java.util.List;

/*
 Everything the pantry page needs for one profile, in one object.
 Later this serialises straight to JSON for the API.
 */
public record PantryView(UserProfile profile, List<PantryEntry> entries) {

    public PantryView {
        entries = List.copyOf(entries);
    }
}