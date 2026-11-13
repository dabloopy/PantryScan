package com.pantryscan.service.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Offline AgentClient: returns the contents of one file from the classpath,
 * whatever the prompt. Used when agent.mode=recorded — the demo, CI, and any
 * clone without an API key.
 *
 * It ignores the prompt on purpose. The recording is captured once from the
 * live model with the demo pantry and profile (see docs/DEMO.md), so for the
 * scripted demo it IS the right answer. The prompt is logged at DEBUG so you
 * can see what the live client would have sent.
 */
public class RecordedAgentClient implements AgentClient {

    private static final Logger log = LoggerFactory.getLogger(RecordedAgentClient.class);

    private final String response;

    /** @param resourcePath classpath location, e.g. "agent-recordings/default.txt" */
    public RecordedAgentClient(String resourcePath) {
        this.response = load(resourcePath);
    }

    @Override
    public String complete(String system, String user) {
        log.debug("recorded mode: ignoring prompt ({} chars system, {} chars user)",
                system == null ? 0 : system.length(), user == null ? 0 : user.length());
        return response;
    }

    // Read the whole file once at construction. Fail at startup, not on the
    // first request, if the recording is missing — the demo should die early.
    private static String load(String resourcePath) {
        try (InputStream in = RecordedAgentClient.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new AgentException("no agent recording on the classpath at " + resourcePath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AgentException("could not read agent recording " + resourcePath, e);
        }
    }
}