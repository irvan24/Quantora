package com.quantora.backend.portfolio.valuation;

import com.quantora.backend.marketdata.model.CompanyQuote;
import com.quantora.backend.portfolio.dto.HoldingResponse;
import com.quantora.backend.portfolio.dto.HoldingThesis;
import com.quantora.backend.portfolio.dto.PortfolioResponse;
import com.quantora.backend.portfolio.dto.PortfolioSummary;
import com.quantora.backend.portfolio.entity.PortfolioHolding;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.quantora.backend.portfolio.valuation.PortfolioMath.money;
import static com.quantora.backend.portfolio.valuation.PortfolioMath.plain;
import static com.quantora.backend.portfolio.valuation.PortfolioMath.ratio;
import static com.quantora.backend.portfolio.valuation.PortfolioMath.sum;

/**
 * Values declared positions against their latest quotes. A holding without a quote keeps null
 * figures and stays out of totals and weights; totals are null when currencies differ, because
 * Quantora does not convert currencies.
 */
public final class PortfolioValuation {

    private PortfolioValuation() {
    }

    /** {@code quotes} is aligned with {@code holdings}; a null entry means the price is unavailable. */
    public static PortfolioResponse value(
            List<PortfolioHolding> holdings,
            List<CompanyQuote> quotes,
            Map<String, HoldingThesis> thesesBySymbol
    ) {
        List<Priced> priced = new ArrayList<>();
        for (int i = 0; i < holdings.size(); i++) {
            priced.add(Priced.of(holdings.get(i), quotes.get(i)));
        }
        String currency = singleCurrency(holdings);
        boolean mixed = !holdings.isEmpty() && currency == null;
        BigDecimal pricedValue = mixed ? null : sum(priced.stream().map(Priced::marketValue).filter(Objects::nonNull).toList());

        List<HoldingResponse> rows = priced.stream()
                .map(row -> row.toResponse(weight(row.marketValue(), pricedValue), thesesBySymbol.get(row.holding().getSymbol())))
                .sorted(Comparator.comparing(HoldingResponse::marketValue, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return new PortfolioResponse(summary(priced, currency, mixed), rows);
    }

    /** One position on its own, without weight or thesis: used for add and edit responses. */
    public static HoldingResponse holding(PortfolioHolding holding, CompanyQuote quote) {
        return Priced.of(holding, quote).toResponse(null, null);
    }

    /** The currency shared by every holding, or null when they differ or one is unknown. */
    public static String singleCurrency(List<PortfolioHolding> holdings) {
        List<String> currencies = holdings.stream().map(PortfolioHolding::getCurrency).distinct().toList();
        return currencies.size() == 1 ? currencies.getFirst() : null;
    }

    private static PortfolioSummary summary(List<Priced> priced, String currency, boolean mixed) {
        List<Priced> withPrice = priced.stream().filter(row -> row.marketValue() != null).toList();
        // The oldest quote: showing the newest would overstate how fresh the totals are.
        Instant asOf = withPrice.stream()
                .map(Priced::priceAsOf)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
        if (mixed || withPrice.isEmpty()) {
            return new PortfolioSummary(currency, mixed, priced.size(), withPrice.size(), null, null, null, null, null, null, asOf);
        }
        BigDecimal value = sum(withPrice.stream().map(Priced::marketValue).toList());
        BigDecimal cost = sum(withPrice.stream().map(Priced::costBasis).toList());
        BigDecimal totalReturn = value.subtract(cost);
        boolean everyDayChange = withPrice.stream().allMatch(row -> row.dayChange() != null);
        BigDecimal dayChange = everyDayChange ? sum(withPrice.stream().map(Priced::dayChange).toList()) : null;
        BigDecimal dayChangePercent = dayChange == null ? null : ratio(dayChange, value.subtract(dayChange));
        return new PortfolioSummary(
                currency,
                false,
                priced.size(),
                withPrice.size(),
                money(value),
                money(cost),
                money(totalReturn),
                ratio(totalReturn, cost),
                money(dayChange),
                dayChangePercent,
                asOf
        );
    }

    private static BigDecimal weight(BigDecimal marketValue, BigDecimal total) {
        return marketValue == null ? null : ratio(marketValue, total);
    }

    private record Priced(PortfolioHolding holding, BigDecimal costBasis, CompanyQuote quote, BigDecimal marketValue, BigDecimal dayChange) {

        static Priced of(PortfolioHolding holding, CompanyQuote quote) {
            CompanyQuote usable = quote != null && quote.price() != null && quote.price().signum() > 0 ? quote : null;
            BigDecimal cost = holding.getShares().multiply(holding.getAveragePrice());
            BigDecimal value = usable == null ? null : holding.getShares().multiply(usable.price());
            BigDecimal day = usable == null || usable.change() == null ? null : holding.getShares().multiply(usable.change());
            return new Priced(holding, cost, usable, value, day);
        }

        Instant priceAsOf() {
            return quote == null ? null : quote.asOf();
        }

        HoldingResponse toResponse(BigDecimal weight, HoldingThesis thesis) {
            BigDecimal totalReturn = marketValue == null ? null : marketValue.subtract(costBasis);
            return new HoldingResponse(
                    holding.getId(),
                    holding.getSymbol(),
                    holding.getName(),
                    holding.getCurrency(),
                    plain(holding.getShares()),
                    plain(holding.getAveragePrice()),
                    holding.getPurchaseDate(),
                    money(costBasis),
                    quote == null ? null : quote.price(),
                    priceAsOf(),
                    money(marketValue),
                    money(totalReturn),
                    ratio(totalReturn, costBasis),
                    money(dayChange),
                    weight,
                    thesis
            );
        }
    }
}
