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

    PlatformResourceController(PlatformRegistry registry, FinancialReadGrants grants) {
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
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(results);
    }

    @GetMapping("/api/platform/resource")
    ResponseEntity<PlatformRegistry.Card> resource(@CurrentUserId Long userId, @RequestParam String id) {
        if (userId == null) throw new NotFoundException("Resource not available");
        var card = registry.resolve(id);
        if (card == null) throw new NotFoundException("Resource not available");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(card);
    }
}
