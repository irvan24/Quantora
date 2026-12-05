package com.quantora.backend.portfolio.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record HoldingRequest(
        @NotBlank(message = "Symbol is required")
        @Size(max = 20, message = "Symbol must be at most 20 characters")
        String symbol,

        @NotNull(message = "Number of shares is required")
        @DecimalMin(value = "0", inclusive = false, message = "Number of shares must be greater than zero")
        @Digits(integer = 12, fraction = 8, message = "Number of shares has too many digits")
        BigDecimal shares,

        @NotNull(message = "Average purchase price is required")
        @DecimalMin(value = "0", inclusive = false, message = "Average purchase price must be greater than zero")
        @Digits(integer = 12, fraction = 8, message = "Average purchase price has too many digits")
        BigDecimal averagePrice,

        @PastOrPresent(message = "Purchase date can't be in the future")
        LocalDate purchaseDate
) {
}
