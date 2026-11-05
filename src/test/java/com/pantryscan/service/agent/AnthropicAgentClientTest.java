package com.pantryscan.service.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.junit.jupiter.api.Assertions.*;

class AnthropicAgentClientTest {

    @Test
    void blankKeyFailsOnCallNotConstruction() {
        AgentClient client = new AnthropicAgentClient("", "claude-sonnet-4-5", 64);

        AgentException e = assertThrows(AgentException.class, () -> client.complete("s", "u"));
        assertTrue(e.getMessage().contains("ANTHROPIC_API_KEY"));
    }

    // Real call. Skipped unless ANTHROPIC_API_KEY is set in the shell —
    // CI and teammates without a key never hit the network.
    @Test
    @EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
    void liveCallReturnsText() {
        AgentClient client = new AnthropicAgentClient(
                System.getenv("ANTHROPIC_API_KEY"), "claude-sonnet-4-5", 64);

        String reply = client.complete("Reply with exactly one word.", "Say: pantry");

        assertFalse(reply.isBlank());
        assertTrue(reply.toLowerCase().contains("pantry"));
    }
}