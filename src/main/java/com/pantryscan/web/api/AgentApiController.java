package com.pantryscan.web.api;

import com.pantryscan.service.agent.AgentClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/agent/ping — proves the agent wiring end to end: config picked an
 * implementation, the call went through, text came back. Costs one small
 * live call in live mode; free in recorded mode. Kept after Sprint 6 as the
 * first thing to check if suggestions stop working.
 */
@RestController
@RequestMapping("/api/agent")
public class AgentApiController {

    private final AgentClient agent;
    private final String mode;

    public AgentApiController(AgentClient agent, @Value("${agent.mode}") String mode) {
        this.agent = agent;
        this.mode = mode;
    }

    @GetMapping("/ping")
    public Ping ping() {
        String reply = agent.complete("Reply with exactly one word.", "Say: pantry");
        return new Ping(mode, reply.strip());
    }

    public record Ping(String mode, String reply) {}
}