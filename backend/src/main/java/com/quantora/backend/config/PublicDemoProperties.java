package com.quantora.backend.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@ConfigurationProperties(prefix = "quantora.demo")
@Validated
public record PublicDemoProperties(
        boolean enabled,
        @Positive int sessionsPerIpPerDay,
        @Positive int sessionsGlobalPerDay,
        @Min(0) int chatMessagesPerIpPerDay,
        @Min(0) int webSearchesPerIpPerMonth,
        @Min(0) int documentAnalysesPerIpPerMonth,
        @Min(0) int deepResearchPerIpPerMonth,
        @Min(0) int chatMessagesGlobalPerDay,
        @Min(0) int webSearchesGlobalPerMonth,
        @Min(0) int documentAnalysesGlobalPerMonth,
        @Min(0) int deepResearchGlobalPerMonth,
        @NotNull Duration guestRetention
) {
    public PublicDemoProperties {
        if (guestRetention != null && (guestRetention.isZero() || guestRetention.isNegative())) {
            throw new IllegalArgumentException("quantora.demo.guest-retention must be positive");
        }
    }

    public int ipLimit(String operation) {
        return switch (operation) {
            case "CHAT_MESSAGE" -> chatMessagesPerIpPerDay;
            case "WEB_SEARCH" -> webSearchesPerIpPerMonth;
            case "DOCUMENT_ANALYSIS" -> documentAnalysesPerIpPerMonth;
            case "DEEP_RESEARCH" -> deepResearchPerIpPerMonth;
            case "DEMO_SESSION" -> sessionsPerIpPerDay;
            default -> 0;
        };
    }

    public int globalLimit(String operation) {
        return switch (operation) {
            case "CHAT_MESSAGE" -> chatMessagesGlobalPerDay;
            case "WEB_SEARCH" -> webSearchesGlobalPerMonth;
            case "DOCUMENT_ANALYSIS" -> documentAnalysesGlobalPerMonth;
            case "DEEP_RESEARCH" -> deepResearchGlobalPerMonth;
            case "DEMO_SESSION" -> sessionsGlobalPerDay;
            default -> 0;
        };
    }
}
