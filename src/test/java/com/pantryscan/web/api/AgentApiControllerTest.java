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
 * Web-layer test: only the controller and the @ControllerAdvice classes are
 * loaded, no database, no AgentConfig. The AgentClient is a Mockito mock, so
 * these run with no key and no network and prove two things: the controller
 * shapes the JSON correctly, and an AgentException becomes a 502.
 */
@WebMvcTest(AgentApiController.class)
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