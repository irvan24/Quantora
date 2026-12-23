package com.quantora.backend.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "sapio.quota")
@Validated
public record UsageQuotaProperties(
        boolean enabled,
        @Positive int concurrentGenerations,
        @NotNull @Valid PlanLimits free,
        @NotNull @Valid PlanLimits pro
) {
    public record PlanLimits(
            @Min(0) int chatMessagesPerDay,
            @Min(0) int webSearchesPerMonth,
            @Min(0) int documentAnalysesPerMonth,
            @Min(0) int deepResearchPerMonth
    ) {
    }
}
