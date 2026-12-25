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
    void publicSearchConsumesGrantWithoutForwardingItsOwner() {
        var grants = new com.quantora.backend.marketdata.internal.FinancialReadGrants(false, "");
        var service = org.mockito.Mockito.mock(RagRetrievalService.class);
        var controller = new RagRetrievalController(service, grants, RAG_KEY);
        var request = java.util.UUID.randomUUID();
        var grant = grants.issue(request, java.time.Duration.ofSeconds(30), 42L);
        var query = new tools.jackson.databind.ObjectMapper().createObjectNode().putNull("owner_id");
        org.assertj.core.api.Assertions.assertThat(controller.searchPublic(RAG_KEY, grant, "different", query)
                .getStatusCode().value()).isEqualTo(403);
        org.assertj.core.api.Assertions.assertThat(controller.searchPublic(RAG_KEY, grant, request.toString(),
                query.deepCopy().put("owner_id", 42)).getStatusCode().value()).isEqualTo(403);
        org.assertj.core.api.Assertions.assertThat(controller.searchPublic(RAG_KEY, grant, request.toString(), query)
                .getStatusCode().value()).isEqualTo(200);
        org.mockito.Mockito.verify(service).search(query);
    }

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
    void publicSearchRejectsAMissingServiceKeyOrGrant() throws Exception {
        mockMvc.perform(post("/internal/ai/rag/public/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/internal/ai/rag/public/search")
                        .header("X-Rag-Storage-Service-Key", RAG_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/internal/ai/rag/public/visible-passages")
                        .header("X-Rag-Storage-Service-Key", RAG_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passages\":[]}"))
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
