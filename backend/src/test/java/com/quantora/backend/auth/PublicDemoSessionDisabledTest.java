package com.quantora.backend.auth;

import com.quantora.backend.auth.security.JwtService;
import com.quantora.backend.auth.security.UserPrincipal;
import com.quantora.backend.auth.service.RefreshTokenService;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PublicDemoSessionDisabledTest extends ApiTestSupport {

    @Autowired
    private UserRepository users;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private RefreshTokenService refreshTokens;

    @Test
    void demoSessionIsHiddenWhenPublicDemoIsOff() throws Exception {
        mockMvc.perform(post("/api/auth/demo-session"))
                .andExpect(status().isNotFound());
    }

    @Test
    void conversationsStillRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/conversations"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void existingGuestAccessAndRefreshTokensStopWorkingWhenTheDemoIsOff() throws Exception {
        User guest = users.saveAndFlush(User.builder()
                .firstName("Guest")
                .email("anon-" + UUID.randomUUID() + "@anonymous.quantora.test")
                .password("unused-hash")
                .role(Role.USER)
                .emailVerified(true)
                .onboardingCompleted(true)
                .anonymous(true)
                .lastSeenAt(LocalDateTime.now())
                .build());
        String accessToken = jwtService.generateToken(UserPrincipal.from(guest));
        String refreshToken = refreshTokens.createRefreshToken(guest);

        mockMvc.perform(get("/api/conversations").with(bearer(accessToken)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(jsonPost("/api/auth/refresh", java.util.Map.of("refreshToken", refreshToken)))
                .andExpect(status().isUnauthorized());
    }
}
