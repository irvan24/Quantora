package com.quantora.backend.platform;

import com.quantora.backend.auth.security.CurrentUserId;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.marketdata.internal.FinancialReadGrants;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PlatformResourceController {
    private final PlatformRegistry registry;

    private final FinancialReadGrants grants;
    private final com.quantora.backend.conversation.repository.ConversationRepository conversations;

    PlatformResourceController(PlatformRegistry registry, FinancialReadGrants grants,
                               com.quantora.backend.conversation.repository.ConversationRepository conversations) {
        this.conversations = conversations;
        this.registry = registry;
        this.grants = grants;
    }

    record LearnQuery(String query, Boolean beginner) {}

    @PostMapping("/internal/ai/learn/search")
    ResponseEntity<List<PlatformRegistry.LearnResult>> searchLearn(
            @RequestHeader(name = "X-Learn-Grant", required = false) String token,
            @RequestHeader(name = "X-Request-ID", required = false) String requestId,
            @RequestHeader(name = "X-Financial-Service-Key", required = false) String credential,
            @RequestBody LearnQuery input) {
        if (!grants.consumeLearnRead(token, requestId, credential)) return ResponseEntity.status(403).build();
        var query = input.query() == null ? "" : input.query().strip();
        if (query.length() < 2 || query.length() > 160 || query.chars().anyMatch(Character::isISOControl)) {
            return ResponseEntity.badRequest().build();
        }
        var results = registry.searchLearn(query, Boolean.TRUE.equals(input.beginner()));
        grants.recordLearnResults(token, requestId, results.stream().map(PlatformRegistry.LearnResult::resourceId).toList());
        if (!grants.active(token)) return ResponseEntity.status(403).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(results);
    }

    record ReadRequest(String resourceId) {}

    @PostMapping("/internal/ai/learn/read")
    ResponseEntity<PlatformRegistry.Material> read(
            @RequestHeader(name = "X-Learn-Grant", required = false) String token,
            @RequestHeader(name = "X-Request-ID", required = false) String requestId,
            @RequestHeader(name = "X-Financial-Service-Key", required = false) String credential,
            @RequestBody ReadRequest input) {
        if (!grants.consumeLearnRead(token, requestId, credential) || input.resourceId() == null
                || !grants.containsLearnResults(token, requestId, List.of(input.resourceId())))
            return ResponseEntity.status(403).build();
        var result = registry.material(input.resourceId());
        if (result == null || !grants.active(token)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @GetMapping("/api/platform/resource")
    ResponseEntity<PlatformRegistry.Card> resource(@CurrentUserId Long userId, @RequestParam String id) {
        if (userId == null) throw new NotFoundException("Resource not available");
        if (id.matches("conversation:[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")) {
            var conversation = conversations.findByIdAndUserId(java.util.UUID.fromString(id.substring(13)), userId)
                    .orElseThrow(() -> new NotFoundException("Resource not available"));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PlatformRegistry.Card(
                    "feature_card", id, conversation.getTitle(), "Open the saved conversation and its sources.",
                    "/sapio-ai/" + conversation.getId(), null, null, null, null, null));
        }
        var card = registry.resolve(id);
        if (card == null) throw new NotFoundException("Resource not available");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(card);
    }
}
