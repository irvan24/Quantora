package com.quantora.backend.reflect;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.support.ApiTestSupport;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ThesisLifecycleTest extends ApiTestSupport {

    @Test
    void draftThenSaveThenReviewMovesTheStatus() throws Exception {
        Session session = register(uniqueEmail("thesis-lifecycle"));
        String token = session.accessToken();

        long id = create(token, thesis("AAPL", "DRAFT"));
        mockMvc.perform(get("/api/theses/" + id).with(bearer(token)))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.needsReview").value(false));

        mockMvc.perform(jsonPut("/api/theses/" + id, thesis("AAPL", "ACTIVE")).with(bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.needsReview").value(true));

        review(token, id, "WATCHING");
        mockMvc.perform(jsonPut("/api/theses/" + id, thesis("AAPL", "ACTIVE")).with(bearer(token)))
                .andExpect(jsonPath("$.status").value("NEEDS_REVIEW"));

        review(token, id, "STILL_VALID");
        mockMvc.perform(get("/api/theses/" + id).with(bearer(token)))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.needsReview").value(false));
    }

    @Test
    void draftsDoNotCountAsNeedingReview() throws Exception {
        Session session = register(uniqueEmail("thesis-draft-summary"));
        create(session.accessToken(), thesis("AAPL", "DRAFT"));

        mockMvc.perform(get("/api/theses/summary").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.needingReview").value(0));
    }

    @Test
    void clientsCannotSetNeedsReviewButCanArchive() throws Exception {
        Session session = register(uniqueEmail("thesis-status-input"));
        String token = session.accessToken();

        mockMvc.perform(jsonPost("/api/theses", thesis("AAPL", "NEEDS_REVIEW")).with(bearer(token)))
                .andExpect(status().isBadRequest());

        long id = create(token, thesis("AAPL", "ACTIVE"));
        mockMvc.perform(jsonPut("/api/theses/" + id, thesis("AAPL", "ARCHIVED")).with(bearer(token)))
                .andExpect(jsonPath("$.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.needsReview").value(false));
    }

    @Test
    void symbolsAreNormalizedLikeEverywhereElse() throws Exception {
        Session session = register(uniqueEmail("thesis-symbol"));

        mockMvc.perform(jsonPost("/api/theses", thesis(" aapl ", "ACTIVE")).with(bearer(session.accessToken())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.symbol").value("AAPL"));
        mockMvc.perform(jsonPost("/api/theses", thesis("not a ticker!", "ACTIVE")).with(bearer(session.accessToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsArePagedAndFilterableBySymbol() throws Exception {
        Session session = register(uniqueEmail("thesis-paging"));
        String token = session.accessToken();
        create(token, thesis("AAPL", "ACTIVE"));
        create(token, thesis("MSFT", "ACTIVE"));
        create(token, thesis("NKE", "DRAFT"));

        mockMvc.perform(get("/api/theses").param("size", "2").with(bearer(token)))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].symbol").value("NKE"))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));
        mockMvc.perform(get("/api/theses").param("size", "2").param("page", "1").with(bearer(token)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.hasNext").value(false));
        mockMvc.perform(get("/api/theses").param("symbol", "msft").with(bearer(token)))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].symbol").value("MSFT"));
        mockMvc.perform(get("/api/theses").param("size", "5000").with(bearer(token)))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void journalIsPagedNewestFirst() throws Exception {
        Session session = register(uniqueEmail("journal-paging"));
        for (String body : new String[]{"First", "Second", "Third"}) {
            mockMvc.perform(jsonPost("/api/journal", Map.of("body", body)).with(bearer(session.accessToken())))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(get("/api/journal").param("size", "2").with(bearer(session.accessToken())))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].body").value("Third"))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void missingResourcesAreNotFoundAndAnonymousCallsAreUnauthorized() throws Exception {
        Session session = register(uniqueEmail("thesis-missing"));

        mockMvc.perform(get("/api/theses/987654321").with(bearer(session.accessToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Thesis not found"));
        mockMvc.perform(get("/api/theses/987654321/reviews").with(bearer(session.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/journal/987654321")
                        .with(bearer(session.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/theses"))
                .andExpect(status().isUnauthorized());
    }

    private long create(String token, Map<String, Object> payload) throws Exception {
        String body = mockMvc.perform(jsonPost("/api/theses", payload).with(bearer(token)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void review(String token, long id, String verdict) throws Exception {
        mockMvc.perform(jsonPost("/api/theses/" + id + "/reviews", Map.of("verdict", verdict)).with(bearer(token)))
                .andExpect(status().isCreated());
    }

    private static Map<String, Object> thesis(String symbol, String status) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", symbol.trim() + " thesis");
        payload.put("symbol", symbol);
        payload.put("thesisBody", "Durable advantage.");
        payload.put("status", status);
        return payload;
    }
}
