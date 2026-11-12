package com.pantryscan.web.api;

import com.pantryscan.service.agent.AgentClient;
import com.pantryscan.service.agent.AgentException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer test: only the controller and the @ControllerAdvice classes are loaded into the test context.
 * The AgentClient bean is replaced with a Mockito mock.
 *
 * pingReturnsModeAndReply() proves that the controller echoes the agent.mode property.
 * The value is pinned with @TestPropertySource so a developer's local .env (which
 * application.yml imports) can't change the outcome.
 * agentFailureIs502() proves that an AgentException is converted to a 502.
 */
@WebMvcTest(AgentApiController.class)
@org.springframework.test.context.TestPropertySource(properties = "agent.mode=recorded")
class AgentApiControllerTest {

    @Autowired
    private MockMvc mvc;

    // Replaces the AgentClient bean in this test's context with a mock.
    @MockitoBean
    private AgentClient agent;

    @Test
    void pingReturnsModeAndReply() throws Exception {
        when(agent.complete(anyString(), anyString())).thenReturn("pantry");

        mvc.perform(get("/api/agent/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("recorded"))   // default from application.yml
                .andExpect(jsonPath("$.reply").value("pantry"));
    }

    @Test
    void agentFailureIs502() throws Exception {
        when(agent.complete(anyString(), anyString())).thenThrow(new AgentException("no key"));

        mvc.perform(get("/api/agent/ping"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value(containsString("no key")));
    }
}