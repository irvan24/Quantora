package com.quantora.backend.rag;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;


@RestController
public class RagIndexController {
    private final RagIndexService index;
    private final RagServiceKey key;

    public RagIndexController(RagIndexService index, @Value("${SAPIO_RAG_STORAGE_SERVICE_KEY:}") String key) {
        this.index = index;
        this.key = new RagServiceKey(key);
    }

    @PostMapping("/internal/ai/rag/index")
    public ResponseEntity<RagIndexService.Receipt> index(
            @RequestHeader(value = "X-Rag-Storage-Service-Key", required = false) String secret,
            @RequestBody JsonNode body) {
        if (!key.matches(secret)) {
            return ResponseEntity.status(403).cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(index.index(body));
    }
}
