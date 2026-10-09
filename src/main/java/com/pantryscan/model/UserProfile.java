package com.pantryscan.model;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/*
    UserProfile holds abstract type of restrictions to cross reference

  Mutable functions:
    people add(Restriction restriction) and drop rules over time

 (every getter returns a copy --> nothing mutable escapes)
        only way to change a profile is [add/remove] in this class
 */
// Holds name and restrictions declared
public class UserProfile {

    // Database key. Null until the profile is first saved; the repository
    // assigns it once and it never changes after that.
    private Long id;
    private String name;
    private final Set<Restriction> restrictions = new HashSet<>();
    //setting the users profile to name
    public UserProfile(String name) {
        setName(name);
    }


    /* Changing (mutations): only two ways in
    add(Restriction restriction)
    remove(Restriction restriction)
     */

    //Writing its restriction by checking on the Restriction class
    public void add(Restriction restriction) {
        restrictions.add(Objects.requireNonNull(restriction, "restriction"));
    }
    //removing its restriction by checking on the Restriction class
    public void remove(Restriction restriction) {
        restrictions.remove(restriction);
    }
    //name set and argument if not set
    public void setName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        this.name = name.strip();
    }

    /*
     Called by the repository after INSERT (or when loading a row).
     Guarded so an id can't be swapped out from under a saved profile.
     */
    public void assignId(long id) {
        if (this.id != null && this.id != id) {
            throw new IllegalStateException("profile already has id " + this.id);
        }
        this.id = id;
    }

    // Requests:
    //null means "not saved yet"
    public Long getId() {
        return id;
    }

    //set too string so imutable
    public String getName() {
        return name;
    }

    //rules is immutable because its a copy of restrictions
    public Set<Restriction> getRestrictions() {
        return Set.copyOf(restrictions);
    }

    //Rules violation for (hard) which will be excluded for users (alergic or strict diet)
    public Set<Restriction> getHardRestrictions() {
        Set<Restriction> hard = new HashSet<>();
        //get restrictions
        for (Restriction r : restrictions) {
            //set them as hard restrictions (allergies or diets)
            if (r.isHard()) {
                hard.add(r);
            }
        }
        //give back a copy so it doesn't get modified
        return Set.copyOf(hard);
    }

    //rules on violation for lower rank--> (dislikes)
    public Set<Restriction> getSoftRestrictions() {
        Set<Restriction> soft = new HashSet<>();
        for (Restriction r : restrictions) {
            //add as long as is not in hard restriction
            if (!r.isHard()) {
                soft.add(r);
            }
        }
        //return copy
        return Set.copyOf(soft);
    }


    /* items forbidden from the pantry:
        this is where the constraints will to check against pantry
        checks -> if item is excluded from users(True if any hard restrictions are violated)

        We will use this to build the agents verdict on suggsesting food later
     */
    public boolean forbids(PantryItem item) {
        for (Restriction r : restrictions) {
            if (r.isHard() && r.isViolatedBy(item)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return name + " " + restrictions;
    }
}