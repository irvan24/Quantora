package com.quantora.backend.portfolio.valuation;

import com.quantora.backend.marketdata.model.PricePoint;
import com.quantora.backend.portfolio.dto.PerformanceResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.quantora.backend.portfolio.valuation.PortfolioValuationTest.holding;
import static org.assertj.core.api.Assertions.assertThat;

class PerformanceSeriesTest {

    private static final LocalDate D1 = LocalDate.of(2026, 1, 5);
    private static final LocalDate D2 = LocalDate.of(2026, 1, 6);
    private static final LocalDate D3 = LocalDate.of(2026, 1, 7);
    private static final LocalDate D4 = LocalDate.of(2026, 1, 8);

    @Test
    void valuesTodaysSharesAtPastClosesInTheSharedWindow() {
        PerformanceResponse response = PerformanceSeries.build(
                List.of(holding("AAPL", "USD", "10", "1"), holding("MSFT", "USD", "2", "1")),
                List.of(
                        List.of(close(D1, "100"), close(D2, "101"), close(D3, "102"), close(D4, "103")),
                        List.of(close(D2, "50"), close(D4, "55"))
                ),
                "USD",
                List.of(close(D1, "400"), close(D2, "401"), close(D4, "405"))
        );

        assertThat(response.points()).extracting(PerformanceResponse.ValuePoint::date).containsExactly(D2, D3, D4);
        assertThat(response.points().get(0).value()).isEqualByComparingTo("1110");
        // MSFT has no close on D3: its D2 close is carried inside the window, never past its last close.
        assertThat(response.points().get(1).value()).isEqualByComparingTo("1120");
        assertThat(response.points().get(2).value()).isEqualByComparingTo("1140");
        assertThat(response.benchmark().points()).extracting(PricePoint::date).containsExactly(D2, D4);
        assertThat(response.unavailableReason()).isNull();
    }

    @Test
    void aStaleHoldingEndsTheSeriesAtItsLastClose() {
        PerformanceResponse response = PerformanceSeries.build(
                List.of(holding("AAPL", "USD", "1", "1"), holding("OLD", "USD", "1", "1")),
                List.of(List.of(close(D1, "10"), close(D4, "13")), List.of(close(D1, "5"), close(D2, "6"))),
                "USD",
                List.of()
        );

        assertThat(response.points()).extracting(PerformanceResponse.ValuePoint::date).containsExactly(D1, D2);
        assertThat(response.benchmark()).isNull();
    }

    @Test
    void holdingsWithoutHistoryAreExcludedAndListed() {
        PerformanceResponse response = PerformanceSeries.build(
                List.of(holding("AAPL", "USD", "1", "1"), holding("NEW", "USD", "1", "1")),
                List.of(List.of(close(D1, "10")), List.of()),
                "USD",
                List.of()
        );

        assertThat(response.excludedSymbols()).containsExactly("NEW");
        assertThat(response.points()).hasSize(1);
    }

    @Test
    void unavailableCasesSayWhy() {
        assertThat(PerformanceSeries.build(List.of(), List.of(), "USD", List.of()).unavailableReason()).isEqualTo("NO_HOLDINGS");
        assertThat(PerformanceSeries.build(List.of(holding("AAPL", null, "1", "1")), List.of(), null, List.of()).unavailableReason())
                .isEqualTo("MIXED_CURRENCIES");
        assertThat(PerformanceSeries.build(List.of(holding("AAPL", "USD", "1", "1")), List.of(List.of()), "USD", List.of()).unavailableReason())
                .isEqualTo("NO_PRICE_HISTORY");
    }

    @Test
    void theUsdBenchmarkIsNotAttachedToAnotherCurrency() {
        PerformanceResponse response = PerformanceSeries.build(
                List.of(holding("SAP.DE", "EUR", "1", "1")),
                List.of(List.of(close(D1, "100"), close(D2, "101"))),
                "EUR",
                List.of(close(D1, "400"), close(D2, "401"))
        );

        assertThat(response.benchmark()).isNull();
        assertThat(PerformanceSeries.benchmarkApplies("EUR")).isFalse();
    }

    private static PricePoint close(LocalDate date, String value) {
        return new PricePoint(date, new BigDecimal(value));
    }
}
