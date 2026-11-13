package com.pantryscan.service.agent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RecordedAgentClientTest {

    @Test
    void returnsTheRecordingRegardlessOfPrompt() {
        AgentClient client = new RecordedAgentClient("agent-recordings/hello.txt");

        assertEquals("hello from the recording", client.complete("sys", "user").strip());
        assertEquals("hello from the recording", client.complete("other", "prompt").strip());
    }

    @Test
    void missingRecordingFailsAtConstruction() {
        AgentException e = assertThrows(AgentException.class,
                () -> new RecordedAgentClient("agent-recordings/does-not-exist.txt"));

        assertTrue(e.getMessage().contains("does-not-exist"));
    }
}