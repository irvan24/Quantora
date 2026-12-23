package com.quantora.backend.portfolio.dto;

import com.quantora.backend.marketdata.model.PricePoint;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Current positions valued at past closing prices. Derived: it is not the account's
 * real history, because Quantora does not know when shares were bought or sold.
 */
public record PerformanceResponse(
        String currency,
        List<ValuePoint> points,
        List<String> excludedSymbols,
        Benchmark benchmark,
        String unavailableReason
) {
    public record ValuePoint(LocalDate date, BigDecimal value) {
    }

    public record Benchmark(String symbol, String label, List<PricePoint> points) {
    }

    public static PerformanceResponse unavailable(String reason) {
        return new PerformanceResponse(null, List.of(), List.of(), null, reason);
    }
}
