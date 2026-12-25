package com.quantora.backend.rag;

import com.quantora.backend.marketdata.internal.FinancialReadGrants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

@RestController
public class RagRetrievalController {
    private static final String SERVICE_KEY = "X-Rag-Storage-Service-Key";
    private final RagRetrievalService retrieval;
    private final RagServiceKey key;
    private final FinancialReadGrants grants;

    public RagRetrievalController(RagRetrievalService retrieval, FinancialReadGrants grants,
                                  @Value("${SAPIO_RAG_STORAGE_SERVICE_KEY:}") String key) {
        this.retrieval = retrieval;
        this.grants = grants;
        this.key = new RagServiceKey(key);
    }

    @PostMapping("/internal/ai/rag/search")
    public ResponseEntity<List<RagRetrievalService.Hit>> search(
            @RequestHeader(value = SERVICE_KEY, required = false) String secret,
            @RequestHeader(value = "X-Document-Grant", required = false) String grant,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId, @RequestBody JsonNode body) {
        if (!key.matches(secret)) return forbidden();
        if (grant != null) {
            Long owner = grants.consumeDocumentRead(grant, requestId);
            if (owner == null || !(body instanceof ObjectNode object)
                    || (body.has("owner_id") && !body.path("owner_id").isNull())) return forbidden();
            body = object.deepCopy().put("owner_id", owner);
        } else if (body.has("owner_id") && !body.path("owner_id").isNull()) {
            return forbidden();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(retrieval.search(body));
    }

    @PostMapping("/internal/ai/rag/visible-passages")
    public ResponseEntity<List<String>> visiblePassages(
            @RequestHeader(value = SERVICE_KEY, required = false) String secret,
            @RequestHeader(value = "X-Document-Grant", required = false) String grant,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId, @RequestBody JsonNode body) {
        if (!key.matches(secret)) return forbidden();
        Long owner = grants.consumeDocumentRead(grant, requestId);
        if (owner == null || !body.isObject() || body.size() != 1) return forbidden();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(retrieval.visiblePassages(owner, body.path("passages")));
    }

    @PostMapping("/internal/ai/rag/public/search")
    public ResponseEntity<List<RagRetrievalService.Hit>> searchPublic(
            @RequestHeader(value = SERVICE_KEY, required = false) String secret,
            @RequestHeader(value = "X-Document-Grant", required = false) String grant,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId, @RequestBody JsonNode body) {
        if (!key.matches(secret) || !body.isObject()
                || (body.has("owner_id") && !body.path("owner_id").isNull())
                || grants.consumeDocumentRead(grant, requestId) == null) return forbidden();
        // Null requester restricts retrieval to published, approved Learn content.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(retrieval.search(body));
    }

    @PostMapping("/internal/ai/rag/public/visible-passages")
    public ResponseEntity<List<String>> visiblePublicPassages(
            @RequestHeader(value = SERVICE_KEY, required = false) String secret,
            @RequestHeader(value = "X-Document-Grant", required = false) String grant,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId, @RequestBody JsonNode body) {
        if (!key.matches(secret) || !body.isObject() || body.size() != 1
                || grants.consumeDocumentRead(grant, requestId) == null) return forbidden();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(retrieval.visiblePassages(null, body.path("passages")));
    }

    @PostMapping("/internal/ai/rag/activate")
    public ResponseEntity<Void> activate(
            @RequestHeader(value = SERVICE_KEY, required = false) String secret, @RequestBody JsonNode body) {
        if (!key.matches(secret)) return forbidden();
        retrieval.activate(body);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static <T> ResponseEntity<T> forbidden() {
        return ResponseEntity.status(403).cacheControl(CacheControl.noStore()).build();
    }
}
