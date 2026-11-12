package com.pantryscan.web.api;

import com.pantryscan.service.agent.AgentSuggestions;
import com.pantryscan.service.agent.SuggestionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/profiles/{id}/suggestions
 * {"suggestions":[{"recipeId","title","reason","substitutions":[...]}],"dropped":[...]}
 *
 * Errors (ApiError JSON): 404 unknown profile, 502 Spoonacular or the model unavailable. 
 * Costs one model call in live mode.
 */
@RestController
public class SuggestionApiController {

    private final SuggestionService suggestions;

    public SuggestionApiController(SuggestionService suggestions) {
        this.suggestions = suggestions;
    }

    @GetMapping("/api/profiles/{id}/suggestions")
    public AgentSuggestions suggest(@PathVariable long id) {
        return suggestions.suggest(id);
    }
}