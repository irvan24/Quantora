package com.quantora.backend.marketdata.sec;

import com.quantora.backend.common.exception.ServiceUnavailableException;
import com.quantora.backend.marketdata.FundamentalDataProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Arrays;

@Component
@ConditionalOnExpression("'${sapio.fundamentals.provider:legacy}' == 'sec' or '${sapio.ai.financial-provider:legacy}' == 'sec'")
class SecFundamentalDataProvider implements FundamentalDataProvider {
    private static final Duration FRESH = Duration.ofHours(6);
    private static final Duration LAST_GOOD = Duration.ofHours(48);
    private static final Duration RETRY = Duration.ofMinutes(5);
    private static final int CAPACITY = 256;

    private final SecEdgarClient edgar;
    private final LinkedHashMap<String, Cached> cache = new LinkedHashMap<>(32, 0.75f, true);
    private final Object[] locks = new Object[64];

    SecFundamentalDataProvider(SecEdgarClient edgar) {
        this.edgar = edgar;
        edgar.requireContact();
        Arrays.setAll(locks, index -> new Object());
    }

    @Override
    public Fundamentals load(String cik) {
        synchronized (locks[Math.floorMod(cik.hashCode(), locks.length)]) {
            return cachedOrFetch(cik);
        }
    }

    private Fundamentals cachedOrFetch(String cik) {
        Instant now = Instant.now();
        Cached entry;
        synchronized (cache) { entry = cache.get(cik); }
        if (entry != null && now.isBefore(entry.retryAfter)) return usable(entry, now);

        try {
            var submissions = edgar.submissions(cik);
            var facts = edgar.companyFacts(cik);
            var data = SecFundamentalsNormalizer.normalize(cik, submissions, facts, Instant.now());
            if (data.summary() == null && entry != null && entry.data != null && entry.data.summary() != null) {
                remember(cik, new Cached(entry.data, now.plus(RETRY)));
                return usable(entry, now);
            }
            remember(cik, new Cached(data, now.plus(FRESH)));
            return data;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (java.io.IOException | RuntimeException ex) {
            // SEC failures never fall back to a different source.
        }
        var failed = new Cached(entry == null ? null : entry.data, now.plus(RETRY));
        remember(cik, failed);
        return usable(failed, now);
    }

    private void remember(String cik, Cached entry) {
        synchronized (cache) {
            cache.put(cik, entry);
            if (cache.size() > CAPACITY) cache.pollFirstEntry();
        }
    }

    private static Fundamentals usable(Cached entry, Instant now) {
        if (entry.data != null && entry.data.retrievedAt().plus(LAST_GOOD).isAfter(now)) return entry.data;
        throw new ServiceUnavailableException("SEC financial statements are temporarily unavailable.");
    }

    private record Cached(Fundamentals data, Instant retryAfter) {}
}
