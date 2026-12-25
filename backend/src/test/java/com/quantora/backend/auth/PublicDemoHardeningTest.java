package com.quantora.backend.auth;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.auth.service.AnonymousGuestCleanupJob;
import com.quantora.backend.conversation.repository.ConversationRepository;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.usage.UsageQuotaService;
import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "quantora.demo.enabled=true",
        "quantora.demo.sessions-per-ip-per-day=1",
        "quantora.demo.chat-messages-per-ip-per-day=1",
        "quantora.demo.document-analyses-per-ip-per-month=5",
        "sapio.quota.free.chat-messages-per-day=10",
        "sapio.quota.free.document-analyses-per-month=0",
        "sapio.quota.free.web-searches-per-month=0"
})
class PublicDemoHardeningTest extends ApiTestSupport {

    @Autowired
    private UserRepository users;

    @Autowired
    private UsageQuotaService quotas;

    @Autowired
    private ConversationRepository conversations;

    @Autowired
    private AnonymousGuestCleanupJob cleanupJob;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void demoSessionDoesNotReplaceAnAuthenticatedAccount() throws Exception {
        String email = uniqueEmail("demo-keep");
        String accessToken = signedInAccessToken(email);
        mockMvc.perform(post("/api/auth/demo-session").with(bearer(accessToken)))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/auth/me").with(bearer(accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void demoSessionResumesTheSameGuestInsteadOfMintingAnotherAccount() throws Exception {
        DemoSession visitor = demoSession("203.0.113.10");
        MvcResult resumed = mockMvc.perform(post("/api/auth/demo-session")
                        .with(bearer(visitor.accessToken()))
                        .with(fromIp("203.0.113.10")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(visitor.email()))
                .andReturn();
        assertThat(JsonPath.read(resumed.getResponse().getContentAsString(), "$.user.email").toString())
                .isEqualTo(visitor.email());
    }

    @Test
    void creatingASecondGuestFromTheSameAddressIsCapped() throws Exception {
        demoSession("203.0.113.20");
        mockMvc.perform(post("/api/auth/demo-session").with(fromIp("203.0.113.20")))
                .andExpect(status().isTooManyRequests());
        mockMvc.perform(post("/api/auth/demo-session").with(fromIp("203.0.113.21")))
                .andExpect(status().isOk());
    }

    @Test
    void anonymousGuestsKeepDocumentAndWebToolsWhenTheFreePlanQuotaIsZero() throws Exception {
        DemoSession visitor = demoSession("203.0.113.50");
        Long guestId = users.findByEmailIgnoreCase(visitor.email()).orElseThrow().getId();
        var paid = quotas.paidTools(guestId);
        assertThat(paid.documents()).isTrue();
        assertThat(paid.webSearch()).isTrue();
        assertThat(paid.documentRemaining()).isEqualTo(5);
    }

    @Test
    void chatQuotaFollowsTheClientAddressAfterANewGuestSession() throws Exception {
        DemoSession first = demoSession("203.0.113.30");
        Long firstId = users.findByEmailIgnoreCase(first.email()).orElseThrow().getId();
        quotas.consumeChat(firstId, UUID.randomUUID().toString());

        User second = guest("203.0.113.30");
        assertThatThrownBy(() -> quotas.consumeChat(second.getId(), UUID.randomUUID().toString()))
                .hasMessageContaining("Daily Sapio AI message limit reached.");
    }

    @Test
    void inactiveGuestsAndTheirConversationsArePurged() throws Exception {
        DemoSession visitor = demoSession("203.0.113.40");
        User guest = users.findByEmailIgnoreCase(visitor.email()).orElseThrow();
        mockMvc.perform(jsonPost("/api/conversations", Map.of("title", "Guest notes"))
                        .with(bearer(visitor.accessToken())))
                .andExpect(status().isCreated());

        guest.setLastSeenAt(LocalDateTime.now().minusDays(8));
        users.save(guest);
        cleanupJob.purge();

        User purged = users.findById(guest.getId()).orElseThrow();
        assertThat(purged.getDeletedAt()).isNotNull();
        assertThat(purged.isAnonymous()).isFalse();
        mockMvc.perform(get("/api/conversations").with(bearer(visitor.accessToken())))
                .andExpect(status().isUnauthorized());
        assertThat(conversations.findAllByUserId(guest.getId(), org.springframework.data.domain.PageRequest.of(0, 10)))
                .isEmpty();
    }

    private String signedInAccessToken(String email) throws Exception {
        users.saveAndFlush(User.builder()
                .firstName("Test")
                .lastName("User")
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .role(Role.USER)
                .emailVerified(true)
                .build());
        MvcResult result = mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private DemoSession demoSession(String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/demo-session").with(fromIp(ip)))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return new DemoSession(
                JsonPath.read(body, "$.accessToken"),
                JsonPath.read(body, "$.user.email")
        );
    }

    private User guest(String ip) {
        User user = User.builder()
                .firstName("Guest")
                .email("anon-" + UUID.randomUUID() + "@anonymous.quantora.test")
                .password("unused-hash")
                .role(com.quantora.backend.user.entity.Role.USER)
                .emailVerified(true)
                .onboardingCompleted(true)
                .anonymous(true)
                .demoIp(ip)
                .lastSeenAt(LocalDateTime.now())
                .build();
        return users.saveAndFlush(user);
    }

    private record DemoSession(String accessToken, String email) {
    }
}
