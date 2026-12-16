package com.quantora.backend.marketdata.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

@Component
public class FinancialReadGrants {
    private final boolean enabled;
    private final byte[] serviceKey;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, Grant> active = new ConcurrentHashMap<>();
    private final Semaphore slots = new Semaphore(64);

    public FinancialReadGrants(@Value("${SAPIO_FINANCIAL_TOOLS_ENABLED:false}") boolean enabled,
                               @Value("${SAPIO_FINANCIAL_SERVICE_KEY:}") String serviceKey) {
        this.enabled = enabled;
        this.serviceKey = serviceKey.getBytes(StandardCharsets.UTF_8);
        if (enabled && this.serviceKey.length < 32) {
            throw new IllegalStateException("SAPIO_FINANCIAL_SERVICE_KEY must be configured for financial tools");
        }
    }

    public boolean authenticate(String supplied) {
        return enabled && supplied != null && supplied.length() <= 256
                && MessageDigest.isEqual(serviceKey, supplied.getBytes(StandardCharsets.UTF_8));
    }

    public boolean active(String token) {
        Grant grant = active.get(token);
        return grant != null && System.nanoTime() - grant.expiresAt < 0;
    }

    public String issue(UUID requestId, Duration duration) {
        return issue(requestId, duration, null);
    }

    public String issue(UUID requestId, Duration duration, Long documentOwner) {
        if ((!enabled && documentOwner == null) || !slots.tryAcquire()) return null;
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        active.put(token, new Grant(requestId.toString(), System.nanoTime() + duration.toNanos(), documentOwner));
        return token;
    }

    public boolean consume(String token, String requestId, int sequence) {
        if (!enabled || token == null || token.length() != 43 || sequence < 1 || sequence > 5) return false;
        Grant grant = active.get(token);
        if (grant == null) return false;
        synchronized (grant) {
            if (active.get(token) != grant || !grant.requestId.equals(requestId)
                    || System.nanoTime() - grant.expiresAt >= 0 || sequence != grant.used + 1) return false;
            grant.used++;
            return true;
        }
    }

    public Long consumeDocumentRead(String token, String requestId) {
        if (token == null || token.length() != 43 || requestId == null) return null;
        Grant grant = active.get(token);
        if (grant == null) return null;
        synchronized (grant) {
            if (active.get(token) != grant || grant.documentOwner == null || !grant.requestId.equals(requestId)
                    || System.nanoTime() - grant.expiresAt >= 0 || grant.documentReads >= 5) return null;
            grant.documentReads++;
            return grant.documentOwner;
        }
    }

    public void revoke(String token) {
        if (token != null && active.remove(token) != null) slots.release();
    }

    private static final class Grant {
        private final String requestId;
        private final long expiresAt;
        private int used;
        private int documentReads;
        private final Long documentOwner;

        private Grant(String requestId, long expiresAt, Long documentOwner) {
            this.requestId = requestId;
            this.expiresAt = expiresAt;
            this.documentOwner = documentOwner;
        }
    }
}
