package com.quantora.backend.auth;

import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "quantora.demo.enabled=true",
        "quantora.auth.cookies.enabled=true"
})
class PublicDemoCookieSessionTest extends ApiTestSupport {

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void demoSessionDoesNotOverwriteSignedInCookies() throws Exception {
        String email = uniqueEmail("demo-cookie");
        users.saveAndFlush(User.builder()
                .firstName("Test")
                .lastName("User")
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .role(Role.USER)
                .emailVerified(true)
                .build());
        MvcResult signedIn = mockMvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        Cookie access = signedIn.getResponse().getCookie("quantora_access");
        Cookie refresh = signedIn.getResponse().getCookie("quantora_refresh");
        assertThat(access).isNotNull();
        assertThat(refresh).isNotNull();

        mockMvc.perform(post("/api/auth/demo-session").cookie(access, refresh))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/auth/me").cookie(access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }
}
