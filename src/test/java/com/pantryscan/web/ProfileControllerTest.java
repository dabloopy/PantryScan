package com.pantryscan.web;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.DietType;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.profile.UserProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 Web layer only: controller + Thymeleaf, no DataSource, no Docker.
 UserProfileService is a Mockito mock; its own logic is covered by
 UserProfileServiceTest.
 */
@WebMvcTest(ProfileController.class)
class ProfileControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean UserProfileService profiles;

    private UserProfile justin;

    @BeforeEach
    void profileExists() {
        justin = new UserProfile("Justin");
        justin.assignId(1);
        justin.add(Restriction.allergy(Allergen.PEANUTS));
        justin.add(Restriction.diet(DietType.VEGETARIAN));
        justin.add(Restriction.dislike("cilantro"));
        when(profiles.get(1)).thenReturn(justin);
        // The real service throws from every lookup of a missing id
        when(profiles.get(99)).thenThrow(new ProfileNotFoundException(99));
        when(profiles.rename(eq(99L), anyString())).thenThrow(new ProfileNotFoundException(99));
    }

    @Test
    void homeListsProfiles() throws Exception {
        when(profiles.list()).thenReturn(List.of(justin));

        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Justin")))
                .andExpect(content().string(containsString("/profiles/1/pantry")));
    }

    @Test
    void createRedirectsToNewProfile() throws Exception {
        UserProfile ana = new UserProfile("Ana");
        ana.assignId(2);
        when(profiles.create("Ana")).thenReturn(ana);

        mvc.perform(post("/profiles").param("name", "Ana"))
                .andExpect(redirectedUrl("/profiles/2"))
                .andExpect(flash().attribute("message", containsString("Ana")));
    }

    @Test
    void createWithBlankNameShowsError() throws Exception {
        mvc.perform(post("/profiles").param("name", "  "))
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attribute("error", "Name is required"));

        verify(profiles, never()).create(anyString());
    }

    @Test
    void showTicksSavedChoices() throws Exception {
        mvc.perform(get("/profiles/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"PEANUTS\" checked")))
                .andExpect(content().string(containsString("value=\"VEGETARIAN\" checked")))
                .andExpect(content().string(containsString("value=\"cilantro\"")));
    }

    @Test
    void updateSavesEveryField() throws Exception {
        when(profiles.updatePreferences(anyLong(), any(), any(), any())).thenReturn(justin);

        mvc.perform(post("/profiles/1")
                        .param("name", "Justin W")
                        .param("allergies", "MILK", "EGGS")
                        .param("diets", "VEGAN")
                        .param("dislikes", "olives,, Cilantro "))
                .andExpect(redirectedUrl("/profiles/1"))
                .andExpect(flash().attribute("message", containsString("Saved")));

        verify(profiles).rename(1, "Justin W");
        verify(profiles).updatePreferences(1,
                Set.of(Allergen.MILK, Allergen.EGGS),
                Set.of(DietType.VEGAN),
                Set.of("olives", "Cilantro"));
    }

    @Test
    void updateWithNothingTickedClearsEverything() throws Exception {
        when(profiles.updatePreferences(anyLong(), any(), any(), any())).thenReturn(justin);

        // Browsers send no "allergies"/"diets" params at all when no box is ticked
        mvc.perform(post("/profiles/1").param("name", "Justin"))
                .andExpect(redirectedUrl("/profiles/1"));

        verify(profiles).updatePreferences(1, Set.of(), Set.of(), Set.of());
    }

    @Test
    void updateWithBlankNameSavesNothing() throws Exception {
        mvc.perform(post("/profiles/1").param("name", ""))
                .andExpect(redirectedUrl("/profiles/1"))
                .andExpect(flash().attribute("error", "Name is required"));

        verify(profiles, never()).rename(anyLong(), anyString());
        verify(profiles, never()).updatePreferences(anyLong(), any(), any(), any());
    }

    @Test
    void deleteRedirectsHome() throws Exception {
        mvc.perform(post("/profiles/1/delete"))
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attribute("message", containsString("Justin")));

        verify(profiles).delete(1);
    }

    @Test
    void unknownProfileIs404() throws Exception {
        mvc.perform(get("/profiles/99")).andExpect(status().isNotFound());
        mvc.perform(post("/profiles/99").param("name", "x")).andExpect(status().isNotFound());
    }
}
