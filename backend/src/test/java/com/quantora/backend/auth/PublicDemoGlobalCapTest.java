package com.quantora.backend.auth;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.usage.UsageQuotaService;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "quantora.demo.enabled=true",
        "quantora.demo.chat-messages-global-per-day=1",
        "quantora.demo.chat-messages-per-ip-per-day=10"
})
class PublicDemoGlobalCapTest extends ApiTestSupport {

    @Autowired
    private UserRepository users;

    @Autowired
    private UsageQuotaService quotas;

    @Test
    void globalChatCapAppliesAcrossAddresses() throws Exception {
        Long first = guestId("203.0.113.50");
        Long second = guestId("203.0.113.51");
        quotas.consumeChat(first, UUID.randomUUID().toString());
        assertThatThrownBy(() -> quotas.consumeChat(second, UUID.randomUUID().toString()))
                .hasMessageContaining("public demo has reached its usage limit");
    }

    private Long guestId(String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/demo-session").with(fromIp(ip)))
                .andExpect(status().isOk())
                .andReturn();
        String email = JsonPath.read(result.getResponse().getContentAsString(), "$.user.email");
        return users.findByEmailIgnoreCase(email).orElseThrow().getId();
    }
}
