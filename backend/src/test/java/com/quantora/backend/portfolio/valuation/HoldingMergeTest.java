package com.quantora.backend.portfolio.valuation;

import com.quantora.backend.portfolio.entity.PortfolioHolding;
import com.quantora.backend.portfolio.exception.HoldingTooLargeException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.quantora.backend.portfolio.valuation.PortfolioValuationTest.holding;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HoldingMergeTest {

    @Test
    void mergesAtTheShareWeightedAverageAndKeepsTheEarliestDate() {
        PortfolioHolding existing = holding("AAPL", "USD", "10", "100");
        existing.setPurchaseDate(LocalDate.of(2025, 6, 1));

        HoldingMerge.apply(existing, new BigDecimal("30"), new BigDecimal("200"), LocalDate.of(2024, 1, 1));

        assertThat(existing.getShares()).isEqualByComparingTo("40");
        assertThat(existing.getAveragePrice()).isEqualByComparingTo("175");
        assertThat(existing.getPurchaseDate()).isEqualTo(LocalDate.of(2024, 1, 1));
    }

    @Test
    void roundsTheAverageToEightDecimals() {
        PortfolioHolding existing = holding("AAPL", "USD", "1", "1");

        HoldingMerge.apply(existing, new BigDecimal("2"), new BigDecimal("2"), null);

        assertThat(existing.getAveragePrice()).isEqualTo(new BigDecimal("1.66666667"));
    }

    @Test
    void refusesToGrowPastTheValidatedSize() {
        PortfolioHolding existing = holding("AAPL", "USD", "999999999999", "1");

        assertThatThrownBy(() -> HoldingMerge.apply(existing, BigDecimal.ONE, BigDecimal.ONE, null))
                .isInstanceOf(HoldingTooLargeException.class);
        assertThat(existing.getShares()).isEqualByComparingTo("999999999999");
    }
}
