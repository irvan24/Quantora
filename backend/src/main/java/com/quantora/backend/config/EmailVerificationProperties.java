package com.quantora.backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "quantora.auth.email-verification")
public record EmailVerificationProperties(
        long expirationMs,
        long resendCooldownMs
) {
}
