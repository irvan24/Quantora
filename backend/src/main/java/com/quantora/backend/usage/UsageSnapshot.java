package com.quantora.backend.usage;

import java.time.Instant;

public record UsageSnapshot(
        String plan,
        Meter concurrentGenerations,
        Meter chatMessages,
        Meter webSearches,
        Meter documentAnalyses,
        Meter deepResearch
) {
    public record Meter(int limit, int used, int remaining, Instant resetsAt) {
    }
}
