package com.pantryscan.service.agent;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;

/**
 * Live AgentClient: one Messages API call per complete().
 *
 * Mirrors SpoonacularClient's shape: the key is given once at construction
 * and never appears in a URL or log; a blank key doesn't stop the app
 * starting — the first call fails with a clear AgentException instead, so a
 * clone without a key still boots in recorded mode.
 *
 * Every SDK failure is translated to AgentException here, at the edge, so
 * nothing outside this package imports com.anthropic.*.
 */
public class AnthropicAgentClient implements AgentClient {

    private final AnthropicClient client;   // null when there is no key
    private final String model;
    private final long maxTokens;

    public AnthropicAgentClient(String apiKey, String model, long maxTokens) {
        String key = apiKey == null ? "" : apiKey.strip();
        this.client = key.isBlank() ? null : AnthropicOkHttpClient.builder().apiKey(key).build();
        this.model = model;
        this.maxTokens = maxTokens;
    }

    @Override
    public String complete(String system, String user) {
        if (client == null) {
            throw new AgentException("no Anthropic API key: set ANTHROPIC_API_KEY in .env or use AGENT_MODE=recorded");
        }

        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(system)
                .addUserMessage(user)
                .build();

        try {
            Message message = client.messages().create(params);
            // stop_reason tells us WHY the model stopped. MAX_TOKENS means the reply
            // was cut off by our budget, so the JSON is almost certainly broken —
            // say that plainly instead of letting the parser report a dangling quote.
            if (message.stopReason().map(r -> r.equals(StopReason.MAX_TOKENS)).orElse(false)) {
                throw new AgentException("agent reply was cut off at " + maxTokens
                        + " tokens; raise agent.max-tokens or send fewer candidates");
            }
            return textOf(message);
        } catch (AnthropicServiceException e) {
            // The API answered with an error status. 401/403: key. 429: rate
            // limit. 5xx: their outage. Everything else: our request was wrong.
            throw new AgentException(describe(e.statusCode()), e);
        } catch (AnthropicIoException e) {
            throw new AgentException("could not reach Anthropic", e);
        } catch (AnthropicException e) {
            throw new AgentException("Anthropic call failed: " + e.getMessage(), e);
        }
    }

    // A reply is a list of content blocks; join the text ones. Tool-use or
    // other block types are ignored — we never ask for them.
    private static String textOf(Message message) {
        StringBuilder out = new StringBuilder();
        for (ContentBlock block : message.content()) {
            block.text().ifPresent(t -> out.append(t.text()));
        }
        return out.toString();
    }

    private static String describe(int status) {
        return switch (status) {
            case 401, 403 -> "Anthropic rejected the API key";
            case 429 -> "Anthropic rate limit reached";
            case 500, 502, 503, 529 -> "Anthropic is unavailable (" + status + ")";
            default -> "Anthropic request failed: " + status;
        };
    }
}