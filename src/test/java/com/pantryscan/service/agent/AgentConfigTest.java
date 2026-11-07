package com.pantryscan.service.agent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AgentConfigTest {

    private final AgentConfig config = new AgentConfig();

    @Test
    void recordedModeBuildsRecordedClient() {
        AgentClient client = config.agentClient("recorded", "any", 10, "");

        assertInstanceOf(RecordedAgentClient.class, client);
    }

    @Test
    void liveModeBuildsAnthropicClientEvenWithoutKey() {
        AgentClient client = config.agentClient("live", "claude-sonnet-4-5", 10, "");

        assertInstanceOf(AnthropicAgentClient.class, client);   // fails on call, not here
    }

    @Test
    void unknownModeRefusesToStart() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> config.agentClient("sometimes", "any", 10, ""));

        assertTrue(e.getMessage().contains("sometimes"));
    }
}