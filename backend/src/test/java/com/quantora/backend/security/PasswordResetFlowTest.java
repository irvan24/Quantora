package com.quantora.backend.security;

import com.quantora.backend.auth.entity.PasswordResetToken;
import com.quantora.backend.auth.repository.PasswordResetTokenRepository;
import com.quantora.backend.auth.security.SecureTokens;
import com.quantora.backend.mail.MailClient;
import com.quantora.backend.mail.stub.StubMailClient;
import com.quantora.backend.support.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PasswordResetFlowTest extends ApiTestSupport {

    @Autowired
    private MailClient mailClient;

    @Autowired
    private PasswordResetTokenRepository resetTokens;

    private StubMailClient stubMailClient;

    @BeforeEach
    void resetStubMail() {
        stubMailClient = (StubMailClient) mailClient;
        stubMailClient.clear();
    }

    @Test
    void fullResetFlowSendsTheLinkChangesThePasswordAndRevokesSessions() throws Exception {
        String email = uniqueEmail("reset-flow");
        Session original = register(email);
        stubMailClient.clear();

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNoContent());

        assertThat(stubMailClient.sent()).hasSize(1);
        StubMailClient.SentMail sent = stubMailClient.sent().get(0);
        assertThat(sent.to()).isEqualTo(email);
        assertThat(sent.subject()).isEqualTo("Reset your password");
        assertThat(sent.resetUrl()).startsWith("http://localhost:3001/reset-password?token=");
        String token = tokenFromUrl(sent.resetUrl());

        mockMvc.perform(get("/api/auth/reset-password").param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("valid"));

        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", token, "password", "NewPassword1!")))
                .andExpect(status().isNoContent());

        mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", "NewPassword1!")))
                .andExpect(status().isOk());

        mockMvc.perform(jsonPost("/api/auth/refresh", Map.of("refreshToken", original.refreshToken())))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").with(bearer(original.accessToken())))
                .andExpect(status().isUnauthorized());

        assertThat(stubMailClient.sent())
                .extracting(StubMailClient.SentMail::subject)
                .contains("Your password has been changed");
    }

    @Test
    void resetTokenIsSingleUse() throws Exception {
        String email = uniqueEmail("reset-single-use");
        register(email);
        stubMailClient.clear();

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNoContent());
        String token = tokenFromUrl(stubMailClient.lastTo(email).resetUrl());

        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", token, "password", "NewPassword1!")))
                .andExpect(status().isNoContent());

        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", token, "password", "AnotherPassword1!")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aNewRequestInvalidatesThePreviousToken() throws Exception {
        String email = uniqueEmail("reset-superseded");
        register(email);
        stubMailClient.clear();

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNoContent());
        String firstToken = tokenFromUrl(stubMailClient.lastTo(email).resetUrl());

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNoContent());
        String secondToken = tokenFromUrl(stubMailClient.lastTo(email).resetUrl());

        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", firstToken, "password", "NewPassword1!")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", secondToken, "password", "NewPassword1!")))
                .andExpect(status().isNoContent());
    }

    @Test
    void expiredResetTokenIsRejected() throws Exception {
        String email = uniqueEmail("reset-expired");
        register(email);
        stubMailClient.clear();

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNoContent());
        String token = tokenFromUrl(stubMailClient.lastTo(email).resetUrl());
        PasswordResetToken stored = resetTokens.findByTokenHash(SecureTokens.hash(token)).orElseThrow();
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        resetTokens.save(stored);

        mockMvc.perform(get("/api/auth/reset-password").param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("expired"));
        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", token, "password", "NewPassword1!")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void garbageOrUnknownTokenIsRejected() throws Exception {
        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", "not-a-real-token", "password", "NewPassword1!")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void weakOrMissingNewPasswordIsRejected() throws Exception {
        String email = uniqueEmail("reset-weak-password");
        register(email);
        stubMailClient.clear();

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", email)))
                .andExpect(status().isNoContent());
        String token = tokenFromUrl(stubMailClient.lastTo(email).resetUrl());

        mockMvc.perform(jsonPost("/api/auth/reset-password", Map.of("token", token, "password", "short1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void unknownEmailRespondsTheSameWayWithoutIssuingATokenOrSendingMail() throws Exception {
        String known = uniqueEmail("known-reset");
        register(known);
        stubMailClient.clear();

        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", uniqueEmail("ghost"))))
                .andExpect(status().isNoContent());
        mockMvc.perform(jsonPost("/api/auth/forgot-password", Map.of("email", known)))
                .andExpect(status().isNoContent());

        assertThat(stubMailClient.sent()).hasSize(1);
        assertThat(stubMailClient.sent().get(0).to()).isEqualTo(known);
    }
}
