package com.quantora.backend.marketdata.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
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

    @org.springframework.beans.factory.annotation.Autowired
    public FinancialReadGrants(@Value("${SAPIO_FINANCIAL_TOOLS_ENABLED:false}") boolean enabled,
                               @Value("${SAPIO_FINANCIAL_SERVICE_KEY:}") String serviceKey,
                               @Value("${SAPIO_LEARN_TOOLS_ENABLED:false}") boolean learn) {
        this.enabled = enabled;
        this.serviceKey = serviceKey.getBytes(StandardCharsets.UTF_8);
        if ((enabled || learn) && (this.serviceKey.length < 32 || serviceKey.length() > 256)) {
            throw new IllegalStateException("SAPIO_FINANCIAL_SERVICE_KEY must be configured for financial or Learn tools");
        }
    }

    public FinancialReadGrants(boolean enabled, String serviceKey) {
        this(enabled, serviceKey, false);
    }

    public boolean authenticate(String supplied) {
        return enabled && supplied != null && supplied.length() <= 256
                && MessageDigest.isEqual(serviceKey, supplied.getBytes(StandardCharsets.UTF_8));
    }

    public boolean active(String token) {
        if (token == null) return false;
        Grant grant = active.get(token);
        return grant != null && System.nanoTime() - grant.expiresAt < 0;
    }

    public String issue(UUID requestId, Duration duration) {
        return issue(requestId, duration, null);
    }

    public String issue(UUID requestId, Duration duration, Long documentOwner) {
        return issue(requestId, duration, documentOwner, false);
    }

    public String issue(UUID requestId, Duration duration, Long documentOwner, boolean learn) {
        if ((!enabled && documentOwner == null && !learn) || !slots.tryAcquire()) return null;
        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        active.put(token, new Grant(requestId.toString(), System.nanoTime() + duration.toNanos(), documentOwner, learn));
        return token;
    }

    public boolean consume(String token, String requestId, int sequence) {
        if (!enabled || token == null || token.length() != 43 || sequence < 1 || sequence > 8) return false;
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

    public boolean consumeLearnRead(String token, String requestId, String serviceCredential) {
        if (serviceKey.length < 32 || serviceCredential == null || serviceCredential.length() > 256
                || !MessageDigest.isEqual(serviceKey, serviceCredential.getBytes(StandardCharsets.UTF_8))) return false;
        Grant grant = learnGrant(token, requestId);
        if (grant == null) return false;
        synchronized (grant) {
            if (learnGrant(token, requestId) != grant || grant.learnReads >= 3) return false;
            grant.learnReads++;
            return true;
        }
    }

    public void recordLearnResults(String token, String requestId, List<String> ids) {
        Grant grant = learnGrant(token, requestId);
        if (grant != null) {
            synchronized (grant) {
                if (learnGrant(token, requestId) == grant) grant.learnResults.addAll(ids);
            }
        }
    }

    public boolean containsLearnResults(String token, String requestId, List<String> ids) {
        Grant grant = learnGrant(token, requestId);
        if (grant == null) return false;
        synchronized (grant) {
            return learnGrant(token, requestId) == grant && grant.learnResults.containsAll(ids);
        }
    }

    private Grant learnGrant(String token, String requestId) {
        if (token == null || token.length() != 43 || requestId == null) return null;
        Grant grant = active.get(token);
        return grant != null && grant.learnResults != null && grant.requestId.equals(requestId)
                && System.nanoTime() - grant.expiresAt < 0 ? grant : null;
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
        private final Set<String> learnResults;
        private int learnReads;

        private Grant(String requestId, long expiresAt, Long documentOwner, boolean learn) {
            this.requestId = requestId;
            this.expiresAt = expiresAt;
            this.documentOwner = documentOwner;
            this.learnResults = learn ? new HashSet<>() : null;
        }
    }
}
