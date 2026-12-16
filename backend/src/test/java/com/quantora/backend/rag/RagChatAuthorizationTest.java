package com.quantora.backend.rag;

import com.quantora.backend.marketdata.internal.FinancialReadGrants;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RagChatAuthorizationTest {
    private static final String KEY = "test-rag-key-for-document-search-only";
    private final FinancialReadGrants grants = new FinancialReadGrants(false, "");
    private final ObjectMapper json = new ObjectMapper();
    private final List<JsonNode> searches = new ArrayList<>();
    private final RagRetrievalService retrieval = new RagRetrievalService(null, json, 8, 32) {
        @Override
        public List<Hit> search(JsonNode body) {
            searches.add(body);
            return List.of();
        }
    };
    private final RagRetrievalController controller = new RagRetrievalController(retrieval, grants, KEY);
    private final UUID requestId = UUID.randomUUID();

    @Test
    void chatGrantBindsOwnerAndRejectsSpoofingWrongRequestAndRevocation() {
        var token = grants.issue(requestId, Duration.ofMinutes(1), 81L);
        var body = json.createObjectNode().putNull("owner_id");
        assertThat(controller.search("wrong", token, requestId.toString(), body).getStatusCode().value())
                .isEqualTo(403);
        assertThat(controller.search(KEY, token, UUID.randomUUID().toString(), body).getStatusCode().value())
                .isEqualTo(403);
        assertThat(controller.search(KEY, token, requestId.toString(), body.deepCopy().put("owner_id", 42))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(searches).isEmpty();

        assertThat(controller.search(KEY, token, requestId.toString(), body).getStatusCode().value())
                .isEqualTo(200);
        assertThat(searches).containsExactly(body.deepCopy().put("owner_id", 81L));
        assertThat(body.path("owner_id").isNull()).isTrue();

        grants.revoke(token);
        assertThat(controller.search(KEY, token, requestId.toString(), body).getStatusCode().value())
                .isEqualTo(403);
    }

    @Test
    void documentReadGrantHasARequestLimit() {
        var token = grants.issue(requestId, Duration.ofMinutes(1), 81L);
        var body = json.createObjectNode();
        for (int i = 0; i < 5; i++) {
            assertThat(controller.search(KEY, token, requestId.toString(), body).getStatusCode().value())
                    .isEqualTo(200);
        }
        assertThat(controller.search(KEY, token, requestId.toString(), body).getStatusCode().value())
                .isEqualTo(403);
    }
}
