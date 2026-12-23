package com.quantora.backend.security;

import com.quantora.backend.auth.entity.EmailVerificationToken;
import com.quantora.backend.auth.repository.EmailVerificationTokenRepository;
import com.quantora.backend.auth.security.SecureTokens;
import com.quantora.backend.mail.MailClient;
import com.quantora.backend.mail.stub.StubMailClient;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EmailVerificationFlowTest extends ApiTestSupport {

    @Autowired
    private MailClient mailClient;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationTokenRepository verificationTokens;

    private StubMailClient stubMailClient;

    @BeforeEach
    void resetStubMail() {
        stubMailClient = (StubMailClient) mailClient;
        stubMailClient.clear();
    }

    @Test
    void registrationSendsAVerificationEmailAndKeepsTheAccountRecoverable() throws Exception {
        String email = uniqueEmail("verify-register");
        Session session = registerUnverified(email);

        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(false));

        assertThat(stubMailClient.lastTo(email)).isNotNull();
        assertThat(stubMailClient.lastTo(email).subject()).isEqualTo("Verify your email address");
        assertThat(stubMailClient.lastTo(email).actionUrl())
                .startsWith("http://localhost:3001/verify-email?token=");

        mockMvc.perform(get("/api/watchlist").with(bearer(session.accessToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Verify your email address to continue."));

        mockMvc.perform(delete("/api/users/me")
                        .contentType("application/json")
                        .content(json(Map.of("password", PASSWORD)))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void inspectingALinkDoesNotConsumeItAndConfirmingVerifiesTheAccount() throws Exception {
        String email = uniqueEmail("verify-success");
        Session session = registerUnverified(email);
        String token = tokenFromUrl(stubMailClient.lastTo(email).actionUrl());

        mockMvc.perform(get("/api/auth/verify-email").param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("valid"));

        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.emailVerified").value(false));

        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        mockMvc.perform(get("/api/watchlist").with(bearer(session.accessToken())))
                .andExpect(status().isOk());
    }

    @Test
    void usedInvalidAndAlreadyVerifiedTokensAreHandled() throws Exception {
        String email = uniqueEmail("verify-reuse");
        registerUnverified(email);
        String token = tokenFromUrl(stubMailClient.lastTo(email).actionUrl());

        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", token)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/verify-email").param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("already_verified"));

        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", "not-a-real-token")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void expiredVerificationTokenIsRejectedWithoutConsumingAFreshLink() throws Exception {
        String email = uniqueEmail("verify-expired");
        registerUnverified(email);
        String token = tokenFromUrl(stubMailClient.lastTo(email).actionUrl());
        EmailVerificationToken stored = verificationTokens.findByTokenHash(SecureTokens.hash(token)).orElseThrow();
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        verificationTokens.save(stored);

        mockMvc.perform(get("/api/auth/verify-email").param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("expired"));
        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", token)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resendIssuesANewTokenAndHonoursThePublicGenericResponse() throws Exception {
        String email = uniqueEmail("verify-resend");
        Session session = registerUnverified(email);
        String first = tokenFromUrl(stubMailClient.lastTo(email).actionUrl());

        mockMvc.perform(jsonPost("/api/auth/resend-verification", Map.of()).with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());

        String second = tokenFromUrl(stubMailClient.lastTo(email).actionUrl());
        assertThat(second).isNotEqualTo(first);

        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", first)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(jsonPost("/api/auth/verify-email", Map.of("token", second)))
                .andExpect(status().isOk());

        mockMvc.perform(jsonPost("/api/auth/resend-verification", Map.of("email", uniqueEmail("ghost"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void mailFailureDuringRegistrationLeavesARecoverableAccount() throws Exception {
        String email = uniqueEmail("verify-mail-fail");
        stubMailClient.failNext();

        Session session = registerUnverified(email);
        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(false));

        mockMvc.perform(jsonPost("/api/auth/resend-verification", Map.of()).with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());
        assertThat(stubMailClient.lastTo(email)).isNotNull();

        verifyEmail(email);
        mockMvc.perform(get("/api/auth/me").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void existingVerifiedAccountsKeepAccess() throws Exception {
        String email = uniqueEmail("legacy-verified");
        Session session = register(email);
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(LocalDateTime.now());
        userRepository.save(user);

        mockMvc.perform(get("/api/watchlist").with(bearer(session.accessToken())))
                .andExpect(status().isOk());
    }
}
