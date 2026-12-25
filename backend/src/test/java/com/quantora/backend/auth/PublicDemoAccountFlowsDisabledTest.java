package com.quantora.backend.auth;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.support.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "quantora.demo.enabled=true")
class PublicDemoAccountFlowsDisabledTest extends ApiTestSupport {

    @Test
    void registrationVerificationAndPasswordResetAreClosed() throws Exception {
        String email = uniqueEmail("demo-closed");
        mockMvc.perform(jsonPost("/api/auth/register", registerPayload(email, PASSWORD)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/auth/verify-email").param("token", "unused"))
                .andExpect(status().isNotFound());
        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", "unused")))
                .andExpect(status().isNotFound());
        mockMvc.perform(jsonPost("/api/auth/resend-verification", Map.of("email", email)))
                .andExpect(status().isNotFound());
        DemoSession visitor = demoSession();
        mockMvc.perform(jsonPost("/api/auth/resend-verification", Map.of()).with(bearer(visitor.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/auth/reset-password").param("token", "unused"))
                .andExpect(status().isNotFound());
        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", "unused", "password", PASSWORD)))
                .andExpect(status().isNotFound());
    }

    @Test
    void anonymousSessionsAndConversationIsolationStayAvailable() throws Exception {
        DemoSession visitor = demoSession();
        DemoSession other = demoSession();

        mockMvc.perform(get("/api/auth/me").with(bearer(visitor.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(visitor.email()));

        UUID conversationId = createConversation(visitor.accessToken(), "Visitor notes");
        mockMvc.perform(get("/api/conversations/" + conversationId).with(bearer(visitor.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Visitor notes"));
        mockMvc.perform(get("/api/conversations/" + conversationId).with(bearer(other.accessToken())))
                .andExpect(status().isNotFound());
    }

    private DemoSession demoSession() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/demo-session"))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return new DemoSession(
                JsonPath.read(body, "$.accessToken"),
                JsonPath.read(body, "$.user.email")
        );
    }

    private UUID createConversation(String accessToken, String title) throws Exception {
        String body = mockMvc.perform(jsonPost("/api/conversations", Map.of("title", title))
                        .with(bearer(accessToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private record DemoSession(String accessToken, String email) {
    }
}
