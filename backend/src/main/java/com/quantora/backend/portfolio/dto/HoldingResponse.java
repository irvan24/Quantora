package com.quantora.backend.portfolio.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One position as the user declared it, plus figures derived from the latest quote.
 * Every derived field is null when the price is unavailable.
 */
public record HoldingResponse(
        Long id,
        String symbol,
        String name,
        String currency,
        BigDecimal shares,
        BigDecimal averagePrice,
        LocalDate purchaseDate,
        BigDecimal costBasis,
        BigDecimal price,
        Instant priceAsOf,
        BigDecimal marketValue,
        BigDecimal totalReturn,
        BigDecimal totalReturnPercent,
        BigDecimal dayChange,
        BigDecimal weight,
        HoldingThesis thesis
) {
}
