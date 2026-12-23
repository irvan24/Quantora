package com.quantora.backend.rag;

import com.quantora.backend.support.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RagSearchAuthorizationTest extends ApiTestSupport {

    private static final String RAG_KEY = "test-rag-storage-key-for-spring-tests";

    @Test
    void searchRejectsAMissingServiceKey() throws Exception {
        mockMvc.perform(post("/internal/ai/rag/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void searchRejectsAPrivateOwnerWithoutADocumentGrant() throws Exception {
        mockMvc.perform(post("/internal/ai/rag/search")
                        .header("X-Rag-Storage-Service-Key", RAG_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("owner_id", 42))))
                .andExpect(status().isForbidden());
    }

    @Test
    void searchRejectsABrowserSessionWithoutTheServiceKey() throws Exception {
        Session session = register(uniqueEmail("rag-browser"));
        mockMvc.perform(post("/internal/ai/rag/search")
                        .with(bearer(session.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }
}
