package com.quantora.backend.auth;

import com.quantora.backend.support.ApiTestSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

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

    @Test
    void demoSessionDoesNotOverwriteSignedInCookies() throws Exception {
        String email = uniqueEmail("demo-cookie");
        MvcResult registered = mockMvc.perform(jsonPost("/api/auth/register", registerPayload(email, PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn();
        verifyEmail(email);
        Cookie access = registered.getResponse().getCookie("quantora_access");
        Cookie refresh = registered.getResponse().getCookie("quantora_refresh");
        assertThat(access).isNotNull();
        assertThat(refresh).isNotNull();

        mockMvc.perform(post("/api/auth/demo-session").cookie(access, refresh))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/auth/me").cookie(access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(JsonPathEmail(registered)));
    }

    private static String JsonPathEmail(MvcResult registered) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(registered.getResponse().getContentAsString(), "$.user.email");
    }
}
