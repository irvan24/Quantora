package com.quantora.backend.portfolio.valuation;

import com.quantora.backend.marketdata.model.CompanyQuote;
import com.quantora.backend.portfolio.dto.HoldingThesis;
import com.quantora.backend.portfolio.dto.PortfolioResponse;
import com.quantora.backend.portfolio.entity.PortfolioHolding;
import com.quantora.backend.reflect.enums.ThesisStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PortfolioValuationTest {

    private static final Instant EARLY = Instant.parse("2026-10-29T09:00:00Z");
    private static final Instant LATE = Instant.parse("2026-10-29T15:00:00Z");

    @Test
    void valuesPricedHoldingsAndWeighsThemAgainstThePricedTotal() {
        PortfolioResponse response = PortfolioValuation.value(
                List.of(holding("AAPL", "USD", "10", "150"), holding("MSFT", "USD", "2", "300")),
                List.of(quote("200", "2", LATE), quote("400", "-5", EARLY)),
                Map.of("AAPL", new HoldingThesis(7L, ThesisStatus.ACTIVE))
        );

        assertThat(response.summary().marketValue()).isEqualByComparingTo("2800");
        assertThat(response.summary().costBasis()).isEqualByComparingTo("2100");
        assertThat(response.summary().totalReturn()).isEqualByComparingTo("700");
        assertThat(response.summary().totalReturnPercent()).isEqualByComparingTo("0.333333");
        assertThat(response.summary().dayChange()).isEqualByComparingTo("10");
        assertThat(response.summary().dayChangePercent()).isEqualByComparingTo("0.003584");
        assertThat(response.summary().asOf()).isEqualTo(EARLY);
        assertThat(response.holdings()).extracting(holding -> holding.symbol()).containsExactly("AAPL", "MSFT");
        assertThat(response.holdings().getFirst().weight()).isEqualByComparingTo("0.714286");
        assertThat(response.holdings().getFirst().thesis().id()).isEqualTo(7L);
        assertThat(response.holdings().get(1).thesis()).isNull();
    }

    @Test
    void aMissingPriceStaysMissingAndOutOfTheTotals() {
        PortfolioResponse response = PortfolioValuation.value(
                List.of(holding("AAPL", "USD", "10", "150"), holding("ZZZ", "USD", "5", "10")),
                Arrays.asList(quote("200", null, LATE), null),
                Map.of()
        );

        assertThat(response.summary().pricedCount()).isEqualTo(1);
        assertThat(response.summary().marketValue()).isEqualByComparingTo("2000");
        assertThat(response.summary().dayChange()).isNull();
        assertThat(response.holdings().get(1).symbol()).isEqualTo("ZZZ");
        assertThat(response.holdings().get(1).marketValue()).isNull();
        assertThat(response.holdings().get(1).totalReturn()).isNull();
        assertThat(response.holdings().get(1).weight()).isNull();
    }

    @Test
    void aZeroPriceIsTreatedAsUnavailableNotAsWorthless() {
        PortfolioResponse response = PortfolioValuation.value(
                List.of(holding("AAPL", "USD", "10", "150")),
                List.of(quote("0", null, LATE)),
                Map.of()
        );

        assertThat(response.holdings().getFirst().price()).isNull();
        assertThat(response.summary().marketValue()).isNull();
    }

    @Test
    void mixedCurrenciesAreNeverSummed() {
        PortfolioResponse response = PortfolioValuation.value(
                List.of(holding("AAPL", "USD", "1", "100"), holding("SAP.DE", "EUR", "1", "100")),
                List.of(quote("110", "1", LATE), quote("120", "1", LATE)),
                Map.of()
        );

        assertThat(response.summary().mixedCurrencies()).isTrue();
        assertThat(response.summary().currency()).isNull();
        assertThat(response.summary().marketValue()).isNull();
        assertThat(response.holdings()).allSatisfy(holding -> assertThat(holding.weight()).isNull());
        assertThat(response.holdings()).allSatisfy(holding -> assertThat(holding.marketValue()).isNotNull());
    }

    @Test
    void sharesAndPricesSerializeWithoutExponents() {
        var response = PortfolioValuation.holding(holding("AAPL", "USD", "10.00000000", "100.50000000"), null);

        assertThat(response.shares().toPlainString()).isEqualTo("10");
        assertThat(response.averagePrice().toPlainString()).isEqualTo("100.5");
        assertThat(response.costBasis()).isEqualByComparingTo("1005");
    }

    @Test
    void currencyCodesAreCaseSensitive() {
        assertThat(PortfolioMath.normalizeCurrency(" USD ")).isEqualTo("USD");
        assertThat(PortfolioMath.normalizeCurrency("GBp")).isNull();
        assertThat(PortfolioMath.normalizeCurrency("usd")).isNull();
    }

    static PortfolioHolding holding(String symbol, String currency, String shares, String price) {
        return PortfolioHolding.builder()
                .symbol(symbol)
                .name(symbol)
                .currency(currency)
                .shares(new BigDecimal(shares))
                .averagePrice(new BigDecimal(price))
                .build();
    }

    private static CompanyQuote quote(String price, String change, Instant asOf) {
        return new CompanyQuote(new BigDecimal(price), change == null ? null : new BigDecimal(change), null, null, null, null, asOf);
    }
}
