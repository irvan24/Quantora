package com.quantora.backend.portfolio.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Totals cover priced holdings only and are null when holdings use more than one
 * currency, because Quantora does not convert currencies.
 */
public record PortfolioSummary(
        String currency,
        boolean mixedCurrencies,
        int holdingsCount,
        int pricedCount,
        BigDecimal marketValue,
        BigDecimal costBasis,
        BigDecimal totalReturn,
        BigDecimal totalReturnPercent,
        BigDecimal dayChange,
        BigDecimal dayChangePercent,
        Instant asOf
) {
}
