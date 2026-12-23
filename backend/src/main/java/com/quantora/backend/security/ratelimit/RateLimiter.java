package com.quantora.backend.security.ratelimit;

/**
 * Counts hits per key in a fixed window. The only implementation today is
 * {@link InMemoryRateLimiter}, which limits one JVM. Running several instances needs a
 * shared implementation (gateway or Redis) behind this interface; callers stay unchanged.
 */
public interface RateLimiter {

    /** Registers one hit for {@code key} and reports whether it is still within {@code limit}. */
    boolean tryAcquire(String key, int limit);

    long retryAfterSeconds();
}
