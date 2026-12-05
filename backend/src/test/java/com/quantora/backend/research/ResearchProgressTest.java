package com.quantora.backend.research;

import com.quantora.backend.support.ApiTestSupport;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ResearchProgressTest extends ApiTestSupport {

    @Test
    void progressStartsEmptyAndIsStoredPerUser() throws Exception {
        Session alice = register(uniqueEmail("progress-alice"));
        Session bob = register(uniqueEmail("progress-bob"));

        mockMvc.perform(get("/api/research/progress/AAPL").with(bearer(alice.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedAreas", hasSize(0)));

        mockMvc.perform(jsonPut("/api/research/progress/aapl", Map.of("reviewedAreas", List.of("RISKS", "BUSINESS")))
                        .with(bearer(alice.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("AAPL"))
                .andExpect(jsonPath("$.reviewedAreas", contains("BUSINESS", "RISKS")));

        mockMvc.perform(get("/api/research/visits").with(bearer(alice.accessToken())))
                .andExpect(jsonPath("$[0].symbol").value("AAPL"))
                .andExpect(jsonPath("$[0].reviewedAreas", contains("BUSINESS", "RISKS")));
        mockMvc.perform(get("/api/research/progress/AAPL").with(bearer(bob.accessToken())))
                .andExpect(jsonPath("$.reviewedAreas", hasSize(0)));
    }

    @Test
    void savingProgressKeepsTheExistingVisit() throws Exception {
        Session session = register(uniqueEmail("progress-visit"));
        mockMvc.perform(jsonPost("/api/research/visits", Map.of("symbol", "AAPL", "section", "FINANCIALS"))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isCreated());

        mockMvc.perform(jsonPut("/api/research/progress/AAPL", Map.of("reviewedAreas", List.of("GROWTH")))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/research/visits").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].viewCount").value(1))
                .andExpect(jsonPath("$[0].reviewedAreas", contains("GROWTH")));
    }

    @Test
    void unknownAreasAreRejected() throws Exception {
        Session session = register(uniqueEmail("progress-invalid"));
        mockMvc.perform(jsonPut("/api/research/progress/AAPL", Map.of("reviewedAreas", List.of("MOOD")))
                        .with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
    }
}
