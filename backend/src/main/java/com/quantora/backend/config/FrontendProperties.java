package com.quantora.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "quantora.auth")
public record FrontendProperties(
        String frontendBaseUrl
) {
    public String requireFrontendBaseUrl() {
        if (frontendBaseUrl == null || frontendBaseUrl.isBlank()) {
            throw new IllegalStateException(
                    "FRONTEND_PUBLIC_URL is required to build email links. Do not derive it from the Host header."
            );
        }
        String value = frontendBaseUrl.trim();
        if (value.endsWith("/")) {
            return value.substring(0, value.length() - 1);
        }
        return value;
    }
}
