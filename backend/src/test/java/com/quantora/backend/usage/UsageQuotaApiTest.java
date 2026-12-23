package com.quantora.backend.usage;

import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.entity.AccountPlan;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "sapio.quota.free.chat-messages-per-day=1",
        "sapio.quota.free.web-searches-per-month=5",
        "sapio.quota.free.document-analyses-per-month=2",
        "sapio.quota.free.deep-research-per-month=0",
        "sapio.quota.pro.chat-messages-per-day=3",
        "quantora.security.rate-limit.api-requests-per-user=4"
})
class UsageQuotaApiTest extends ApiTestSupport {

    @Autowired
    private UserRepository users;

    @Autowired
    private UsageQuotaService quotas;

    @Test
    void usageRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/users/me/usage"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void usageShowsPlanLimitsAndResetDates() throws Exception {
        Session session = register(uniqueEmail("usage"));

        mockMvc.perform(get("/api/users/me/usage").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.chatMessages.limit").value(1))
                .andExpect(jsonPath("$.chatMessages.used").value(0))
                .andExpect(jsonPath("$.chatMessages.remaining").value(1))
                .andExpect(jsonPath("$.chatMessages.resetsAt").isNotEmpty())
                .andExpect(jsonPath("$.deepResearch.limit").value(0))
                .andExpect(jsonPath("$.concurrentGenerations.limit").value(1));
    }

    @Test
    void chatQuotaIsAtomicIdempotentAndReturnsRetryAfter() throws Exception {
        Session session = register(uniqueEmail("chat-quota"));
        Long userId = users.findByEmailIgnoreCase(session.email()).orElseThrow().getId();
        String first = UUID.randomUUID().toString();

        quotas.consumeChat(userId, first);
        quotas.consumeChat(userId, first);

        mockMvc.perform(get("/api/users/me/usage").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chatMessages.used").value(1));

        mockMvc.perform(jsonPost("/api/conversations/messages/stream", Map.of(
                        "clientMessageId", UUID.randomUUID().toString(),
                        "content", "What is free cash flow?"
                )).with(bearer(session.accessToken())).accept("text/event-stream"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.message").value("Daily Sapio AI message limit reached."));
    }

    @Test
    void proPlanUsesTheConfiguredProLimit() throws Exception {
        Session session = register(uniqueEmail("pro-quota"));
        var user = users.findByEmailIgnoreCase(session.email()).orElseThrow();
        user.setPlan(AccountPlan.PRO);
        users.save(user);

        mockMvc.perform(get("/api/users/me/usage").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("PRO"))
                .andExpect(jsonPath("$.chatMessages.limit").value(3));
    }

    @Test
    void authenticatedApiLimitReturnsRetryAfter() throws Exception {
        Session session = register(uniqueEmail("api-limit"));

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(get("/api/users/me/usage").with(bearer(session.accessToken())))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/users/me/usage").with(bearer(session.accessToken())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void authenticatedSessionLookupUsesTheApiLimit() throws Exception {
        Session session = register(uniqueEmail("auth-me-limit"));

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void paidToolsAreIdempotentAndStopAtTheConfiguredLimit() throws Exception {
        Session session = register(uniqueEmail("paid-tools"));
        Long userId = users.findByEmailIgnoreCase(session.email()).orElseThrow().getId();

        quotas.recordPaidTools(userId, "run-1:attempt-1", 2, 1);
        quotas.recordPaidTools(userId, "run-1:attempt-1", 2, 1);
        quotas.recordPaidTools(userId, "run-1:attempt-2", 1, 0);

        mockMvc.perform(get("/api/users/me/usage").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.webSearches.used").value(3))
                .andExpect(jsonPath("$.documentAnalyses.used").value(1));
    }
}
