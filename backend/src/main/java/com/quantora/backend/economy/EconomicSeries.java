package com.quantora.backend.economy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

record EconomicSeries(String id, String countryCode, String indicatorId, String name,
                      String description, String category, String frequency, String unit,
                      String methodology, String adjustment, String provider, String dataset,
                      String version, String key, String producer, boolean producerVerified,
                      String source, String attribution, int registryVersion, boolean approvedFeed,
                      Set<Use> permitted, List<String> dimensions) {
    static final List<String> KEI_DIMENSIONS = List.of("REF_AREA", "FREQ", "MEASURE",
            "UNIT_MEASURE", "ACTIVITY", "ADJUSTMENT", "TRANSFORMATION");
    enum Use {
        DEVELOPMENT_RETRIEVAL, STORAGE, PUBLIC_DISPLAY, COMMERCIAL_USE,
        DERIVED_CALCULATIONS, AI_INFERENCE, AI_ANSWER_RETENTION
    }

    boolean canSync() {
        return approvedFeed && permitted.containsAll(Set.of(Use.DEVELOPMENT_RETRIEVAL, Use.STORAGE));
    }

    boolean canDisplay(boolean commercial) {
        return approvedFeed && permitted.containsAll(Set.of(Use.STORAGE, Use.PUBLIC_DISPLAY))
                && (!commercial || permitted.contains(Use.COMMERCIAL_USE));
    }

    int monthsPerPeriod() {
        return switch (frequency) {
            case "MONTHLY" -> 1;
            case "QUARTERLY" -> 3;
            case "ANNUAL" -> 12;
            default -> throw new IllegalStateException("Unsupported economic frequency: " + frequency);
        };
    }

    LocalDate periodStart(LocalDate date) {
        int months = monthsPerPeriod();
        return date.withDayOfMonth(1).minusMonths((date.getMonthValue() - 1) % months);
    }

    record Point(LocalDate period, BigDecimal value, String status, Instant retrievedAt, LocalDate publishedOn,
                 boolean locallyRevised) {
        Point(LocalDate period, BigDecimal value, String status, Instant retrievedAt, LocalDate publishedOn) {
            this(period, value, status, retrievedAt, publishedOn, false);
        }
    }
}
