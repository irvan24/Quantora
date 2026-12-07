package com.quantora.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties(prefix = "quantora.ai")
public record AiServiceProperties(URI baseUrl, Duration connectTimeout, Duration generationTimeout,
                                  int contextMessageLimit, int contextCharacterBudget) {

    public AiServiceProperties {
        if (baseUrl == null || baseUrl.getHost() == null || baseUrl.getUserInfo() != null
                || baseUrl.getQuery() != null || baseUrl.getFragment() != null
                || !("http".equalsIgnoreCase(baseUrl.getScheme()) || "https".equalsIgnoreCase(baseUrl.getScheme()))) {
            throw new IllegalArgumentException("AI base URL must be an HTTP(S) URL without credentials, query or fragment");
        }
        if (!validTimeout(connectTimeout) || !validTimeout(generationTimeout)) {
            throw new IllegalArgumentException("AI timeouts must be positive and at most one hour");
        }
        if (contextMessageLimit < 1 || contextMessageLimit > 200
                || contextCharacterBudget < 1 || contextCharacterBudget > 1_000_000) {
            throw new IllegalArgumentException("AI context limits are out of range");
        }
    }

    private static boolean validTimeout(Duration timeout) {
        return timeout != null && !timeout.isZero() && !timeout.isNegative()
                && timeout.compareTo(Duration.ofHours(1)) <= 0;
    }
}
