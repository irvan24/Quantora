package com.quantora.backend.reflect;

import com.quantora.backend.support.ApiTestSupport;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ThesisDraftTest extends ApiTestSupport {

    private static final String DRAFT = "{\"view\":\"Strong ecosystem\",\"why\":[]}";

    @Test
    void draftsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/thesis-drafts/AAPL")).andExpect(status().isUnauthorized());
    }

    @Test
    void draftIsSavedPerUserAndSymbol() throws Exception {
        Session alice = register(uniqueEmail("draft-alice"));
        Session bob = register(uniqueEmail("draft-bob"));

        mockMvc.perform(get("/api/thesis-drafts/AAPL").with(bearer(alice.accessToken())))
                .andExpect(status().isNoContent());

        mockMvc.perform(jsonPut("/api/thesis-drafts/aapl", Map.of("content", DRAFT)).with(bearer(alice.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("AAPL"));
        mockMvc.perform(jsonPut("/api/thesis-drafts/AAPL", Map.of("content", DRAFT.replace("Strong", "Stronger"))).with(bearer(alice.accessToken())))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/thesis-drafts/AAPL").with(bearer(alice.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(DRAFT.replace("Strong", "Stronger")));
        mockMvc.perform(get("/api/thesis-drafts/AAPL").with(bearer(bob.accessToken())))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/thesis-drafts/AAPL").with(bearer(alice.accessToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/thesis-drafts/AAPL").with(bearer(alice.accessToken())))
                .andExpect(status().isNoContent());
    }

    @Test
    void savingTheThesisRemovesItsDraft() throws Exception {
        Session session = register(uniqueEmail("draft-promoted"));
        mockMvc.perform(jsonPut("/api/thesis-drafts/AAPL", Map.of("content", DRAFT)).with(bearer(session.accessToken())))
                .andExpect(status().isOk());

        mockMvc.perform(jsonPost("/api/theses", Map.of(
                        "title", "Apple thesis",
                        "symbol", "AAPL",
                        "thesisBody", "Strong ecosystem",
                        "status", "DRAFT")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/thesis-drafts/AAPL").with(bearer(session.accessToken())))
                .andExpect(status().isNoContent());
    }

    @Test
    void invalidSymbolsAndEmptyDraftsAreRejected() throws Exception {
        Session session = register(uniqueEmail("draft-invalid"));
        mockMvc.perform(jsonPut("/api/thesis-drafts/AAPL", Map.of("content", "")).with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/thesis-drafts/not%20valid!").with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
    }
}
