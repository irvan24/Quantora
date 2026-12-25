package com.quantora.backend.auth;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "quantora.demo.enabled=true")
class PublicDemoSessionTest extends ApiTestSupport {

    @Autowired
    private UserRepository users;

    @Test
    void createsAnIsolatedAnonymousSessionThatCanUseConversations() throws Exception {
        DemoSession visitor = demoSession();
        DemoSession other = demoSession();
        User account = users.findByEmailIgnoreCase(visitor.email()).orElseThrow();
        assertThat(account.isAnonymous()).isTrue();
        assertThat(account.isEmailVerified()).isTrue();

        mockMvc.perform(get("/api/auth/me").with(bearer(visitor.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(visitor.email()))
                .andExpect(jsonPath("$.emailVerified").value(true));

        UUID conversationId = createConversation(visitor.accessToken(), "Visitor notes");
        mockMvc.perform(get("/api/conversations/" + conversationId).with(bearer(visitor.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Visitor notes"));
        mockMvc.perform(get("/api/conversations/" + conversationId).with(bearer(other.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/conversations").with(bearer(other.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void anonymousSessionsCannotOpenPlatformAccountApisOrSignInWithAPassword() throws Exception {
        DemoSession visitor = demoSession();
        mockMvc.perform(get("/api/portfolio").with(bearer(visitor.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/research/visits").with(bearer(visitor.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/users/me")
                        .contentType("application/json")
                        .content(json(Map.of("firstName", "Guest")))
                        .with(bearer(visitor.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", visitor.email(), "password", PASSWORD)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", visitor.email())))
                .andExpect(status().isNoContent());
    }

    @Test
    void refreshKeepsTheSameAnonymousAccount() throws Exception {
        DemoSession visitor = demoSession();
        MvcResult refreshed = mockMvc.perform(jsonPost("/api/auth/refresh", Map.of("refreshToken", visitor.refreshToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(visitor.email()))
                .andReturn();
        String accessToken = JsonPath.read(refreshed.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(get("/api/conversations").with(bearer(accessToken)))
                .andExpect(status().isOk());
    }

    private DemoSession demoSession() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/demo-session"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").isString())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return new DemoSession(
                JsonPath.read(body, "$.accessToken"),
                JsonPath.read(body, "$.refreshToken"),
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

    private record DemoSession(String accessToken, String refreshToken, String email) {
    }
}
