package com.pantryscan.web.api;

import com.pantryscan.service.pantry.PantryEntry;
import com.pantryscan.service.pantry.PantryService;
import com.pantryscan.web.api.response.PantryItemResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;


/**
 * Controller for managing pantry items via API endpoints.
 * The controller uses the PantryService to retrieve pantry items for a specific profile.
 * 
 * @RestController = @Controller + @ResponseBody: return values are written
 * straight to the response as JSON instead of being treated as view names.
 * 
 * @RequestMapping("/api/profiles/{profileId}/pantry") maps all methods in 
 * this controller to the specified base path.
 * 
 * GET /api/profiles/{id}/pantry returns a list of PantryItemResponse objects for the profile.
 * 
 */
@RestController
@RequestMapping("/api/profiles/{profileId}/pantry")
public class PantryApiController {

    private final PantryService pantry;

    public PantryApiController(PantryService pantry) {
        this.pantry = pantry;
    }

    @GetMapping
    public List<PantryItemResponse> list(@PathVariable long profileId) {
        List<PantryItemResponse> out = new ArrayList<>();
        for (PantryEntry entry : pantry.view(profileId).entries()) {
            out.add(PantryItemResponse.from(entry));
        }
        return out;
    }
}