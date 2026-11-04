package com.pantryscan.service.agent;

/**
 * The one thing the rest of the app knows about the LLM: give it a system
 * prompt and a user prompt, get text back.
 *
 * Everything that *uses* the agent (RecipeAgent, substitutions, scoring)
 * depends on this interface, never on a concrete class. Which implementation
 * runs — the real Anthropic call or a recorded response — is decided once at
 * startup by AgentConfig from `agent.mode`. That is what makes the offline
 * demo a one-line config change and keeps the agent code testable without a
 * network.
 */
public interface AgentClient {

    /**
     * @param system what the model is and the rules it must follow
     * @param user   the actual request, with the data to reason over
     * @return the model's text reply, never null
     * @throws AgentException if the model could not answer (no key, bad key,
     *                        rate limit, outage)
     */
    String complete(String system, String user);
}