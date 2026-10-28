package com.pantryscan.web.api;

import com.pantryscan.model.Allergen;
import com.pantryscan.model.PantryItem;
import com.pantryscan.model.Restriction;
import com.pantryscan.model.UserProfile;
import com.pantryscan.service.nutrition.NutritionRating;
import com.pantryscan.service.pantry.PantryEntry;
import com.pantryscan.service.pantry.PantryService;
import com.pantryscan.service.pantry.PantryView;
import com.pantryscan.service.profile.ProfileNotFoundException;
import com.pantryscan.service.safety.SafetyChecker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 The JSON pantry endpoint and the error shape. PantryService is mocked; the
 verdicts in the fixture are real so the serialised summary text is real.
 jsonPath("$[0].name") reads into the response body like a tiny query language.
 */
@WebMvcTest(PantryApiController.class)
class PantryApiControllerTest {

    @Autowired MockMvc mvc;

    @MockitoBean PantryService pantry;

    private static PantryView view() {
        UserProfile brian = new UserProfile("Brian");
        brian.assignId(1L);
        brian.add(Restriction.allergy(Allergen.MILK));

        PantryItem nutella = PantryItem.builder("Nutella").barcode("3017620422003")
                .ingredients("Sugar", "Skimmed milk powder").allergens(Allergen.MILK)
                .quantity(400, "g").build();
        nutella.assignId(10L);

        PantryItem rice = PantryItem.builder("Jasmine rice").ingredients("Rice").quantity(1, "kg").build();
        rice.assignId(11L);

        SafetyChecker checker = new SafetyChecker();
        return new PantryView(brian, List.of(
                new PantryEntry(nutella, checker.check(nutella, brian),
                        new NutritionRating("Nutri-Score 2023", 31, 'E')),
                new PantryEntry(rice, checker.check(rice, brian), null)));
    }

    @Test
    void listReturnsOneObjectPerItemWithVerdictAndRating() throws Exception {
        when(pantry.view(1L)).thenReturn(view());

        mvc.perform(get("/api/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(10))
                .andExpect(jsonPath("$[0].name").value("Nutella"))
                .andExpect(jsonPath("$[0].allergens[0]").value("milk"))
                .andExpect(jsonPath("$[0].verdict.status").value("FAIL"))
                .andExpect(jsonPath("$[0].verdict.passed").value(false))
                .andExpect(jsonPath("$[0].rating.grade").value("E"))
                .andExpect(jsonPath("$[0].rating.points").value(31))
                .andExpect(jsonPath("$[1].barcode").isEmpty())      // null -> JSON null
                .andExpect(jsonPath("$[1].verdict.status").value("PASS"))
                .andExpect(jsonPath("$[1].rating").isEmpty());
    }

    @Test
    void emptyPantryIsAnEmptyArray() throws Exception {
        UserProfile p = new UserProfile("Brian");
        p.assignId(1L);
        when(pantry.view(1L)).thenReturn(new PantryView(p, List.of()));

        mvc.perform(get("/api/profiles/1/pantry"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void unknownProfileIs404WithApiErrorBody() throws Exception {
        when(pantry.view(99L)).thenThrow(new ProfileNotFoundException(99L));

        mvc.perform(get("/api/profiles/99/pantry"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("no profile with id 99"));
    }

    @Test
    void unexpectedErrorIs500WithoutLeakingDetail() throws Exception {
        when(pantry.view(1L)).thenThrow(new IllegalStateException("db password is hunter2"));

        mvc.perform(get("/api/profiles/1/pantry"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("unexpected error"));
    }
}