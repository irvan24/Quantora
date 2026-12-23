package com.quantora.backend.security.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Client IP for rate limits. Spring rewrites {@code getRemoteAddr()} from
 * {@code X-Forwarded-For} only when {@code server.forward-headers-strategy} is
 * {@code native} or {@code framework}. This class never reads forwarded headers
 * itself, so a client cannot spoof the limit key while the strategy is {@code none}.
 */
public final class ClientAddress {

    private ClientAddress() {
    }

    public static String of(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address == null || address.isBlank() ? "unknown" : address;
    }
}
