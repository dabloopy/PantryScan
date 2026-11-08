package com.pantryscan.service.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses the AgentClient implementation once, at startup, from agent.mode.
 * This is the only place that knows both implementations exist. Everything
 * else injects the AgentClient interface and gets whichever one this built.
 */
@Configuration
public class AgentConfig {

    private static final Logger log = LoggerFactory.getLogger(AgentConfig.class);

    static final String RECORDING = "agent-recordings/default.txt";

    @Bean
    public AgentClient agentClient(@Value("${agent.mode}") String mode,
                                   @Value("${agent.model}") String model,
                                   @Value("${agent.max-tokens}") long maxTokens,
                                   @Value("${agent.api-key:}") String apiKey) {
        AgentClient client = switch (mode.strip().toLowerCase()) {
            case "live" -> new AnthropicAgentClient(apiKey, model, maxTokens);
            case "recorded" -> new RecordedAgentClient(RECORDING);
            default -> throw new IllegalArgumentException(
                    "agent.mode must be 'live' or 'recorded', got '" + mode + "'");
        };
        // Say which one at startup so a demo running in the wrong mode is
        // obvious in the first screen of logs, not after the first click.
        log.info("Agent mode: {} ({})", mode, client.getClass().getSimpleName());
        return client;
    }
}