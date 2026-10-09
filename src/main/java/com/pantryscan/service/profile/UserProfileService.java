package com.pantryscan.service.profile;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.repository.UserProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/*
 Use cases for a user's profile: create it, look it up, and save the
 allergies, diets, and dislikes they declare.

 Preferences are saved as a whole (updatePreferences replaces every
 restriction), which matches a form: tick the boxes or select preferences then hit save.
 */
@Service
public class UserProfileService {

    private final UserProfileRepository repo;

    public UserProfileService(UserProfileRepository repo) {
        this.repo = repo;
    }

    public UserProfile create(String name) {
        return repo.save(new UserProfile(name));
    }

    public UserProfile get(long id) {
        return repo.findById(id).orElseThrow(() -> new ProfileNotFoundException(id));
    }

    public List<UserProfile> list() {
        return repo.findAll();
    }

    @Transactional
    public UserProfile rename(long id, String name) {
        UserProfile profile = get(id);
        profile.setName(name);
        return repo.save(profile);
    }

    /*
     Replaces every restriction on the profile with exactly these.
     Dislikes are free text: blanks are skipped, and Restriction.dislike
     normalises (IngredientText), so "Cilantro", " cilantro" end up as one rule,
     and so do "Jalapeño"/"jalapeno" and "baker’s yeast"/"baker's yeast".
     */
    @Transactional
    public UserProfile updatePreferences(long id, Set<Allergen> allergies,
                                         Set<DietType> diets, Set<String> dislikes) {
        Objects.requireNonNull(allergies, "allergies");
        Objects.requireNonNull(diets, "diets");
        Objects.requireNonNull(dislikes, "dislikes");

        UserProfile profile = get(id);

        for (Restriction r : profile.getRestrictions()) {
            profile.remove(r);
        }
        for (Allergen a : allergies) {
            profile.add(Restriction.allergy(a));
        }
        for (DietType d : diets) {
            profile.add(Restriction.diet(d));
        }
        for (String d : dislikes) {
            if (d != null && !d.isBlank()) {
                profile.add(Restriction.dislike(d));
            }
        }
        return repo.save(profile);
    }

    public void delete(long id) {
        if (!repo.deleteById(id)) {
            throw new ProfileNotFoundException(id);
        }
    }
}
