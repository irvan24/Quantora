package com.quantora.backend.portfolio.valuation;

import com.quantora.backend.marketdata.model.PricePoint;
import com.quantora.backend.portfolio.dto.PerformanceResponse;
import com.quantora.backend.portfolio.entity.PortfolioHolding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Today's share counts valued at past closes. Derived: it is not the account's history, since
 * Quantora does not know when shares were bought or sold.
 */
public final class PerformanceSeries {

    public static final String BENCHMARK_SYMBOL = "SPY";
    public static final String BENCHMARK_LABEL = "S&P 500 (SPY)";
    public static final String BENCHMARK_CURRENCY = "USD";

    private PerformanceSeries() {
    }

    /** SPY is quoted in USD; comparing it with a portfolio in another currency would mix currencies. */
    public static boolean benchmarkApplies(String currency) {
        return BENCHMARK_CURRENCY.equals(currency);
    }

    /**
     * {@code histories} is aligned with {@code holdings}. A holding without price history is
     * excluded and listed; the series only covers the window where every included holding has
     * its own closes, so no point carries a missing, halted or delisted price forward.
     */
    public static PerformanceResponse build(
            List<PortfolioHolding> holdings,
            List<List<PricePoint>> histories,
            String currency,
            List<PricePoint> benchmarkHistory
    ) {
        if (holdings.isEmpty()) {
            return PerformanceResponse.unavailable("NO_HOLDINGS");
        }
        if (currency == null) {
            return PerformanceResponse.unavailable("MIXED_CURRENCIES");
        }

        List<String> excluded = new ArrayList<>();
        List<PortfolioHolding> included = new ArrayList<>();
        List<NavigableMap<LocalDate, BigDecimal>> closes = new ArrayList<>();
        for (int i = 0; i < holdings.size(); i++) {
            NavigableMap<LocalDate, BigDecimal> series = closesByDate(histories.get(i));
            if (series.isEmpty()) {
                excluded.add(holdings.get(i).getSymbol());
            } else {
                included.add(holdings.get(i));
                closes.add(series);
            }
        }
        if (included.isEmpty()) {
            return new PerformanceResponse(currency, List.of(), excluded, null, "NO_PRICE_HISTORY");
        }

        LocalDate start = closes.stream().map(NavigableMap::firstKey).max(Comparator.naturalOrder()).orElseThrow();
        LocalDate end = closes.stream().map(NavigableMap::lastKey).min(Comparator.naturalOrder()).orElseThrow();
        if (end.isBefore(start)) {
            return new PerformanceResponse(currency, List.of(), excluded, null, "NO_PRICE_HISTORY");
        }
        TreeSet<LocalDate> dates = new TreeSet<>();
        closes.forEach(series -> dates.addAll(series.subMap(start, true, end, true).keySet()));

        List<PerformanceResponse.ValuePoint> points = new ArrayList<>();
        for (LocalDate date : dates) {
            BigDecimal value = BigDecimal.ZERO;
            for (int i = 0; i < included.size(); i++) {
                value = value.add(included.get(i).getShares().multiply(closes.get(i).floorEntry(date).getValue()));
            }
            points.add(new PerformanceResponse.ValuePoint(date, PortfolioMath.money(value)));
        }

        List<PricePoint> benchmark = benchmarkApplies(currency) ? window(benchmarkHistory, start, end) : List.of();
        return new PerformanceResponse(
                currency,
                points,
                excluded,
                benchmark.isEmpty() ? null : new PerformanceResponse.Benchmark(BENCHMARK_SYMBOL, BENCHMARK_LABEL, benchmark),
                null
        );
    }

    private static List<PricePoint> window(List<PricePoint> history, LocalDate start, LocalDate end) {
        return history.stream()
                .filter(point -> point.date() != null && point.close() != null)
                .filter(point -> !point.date().isBefore(start) && !point.date().isAfter(end))
                .sorted(Comparator.comparing(PricePoint::date))
                .toList();
    }

    private static NavigableMap<LocalDate, BigDecimal> closesByDate(List<PricePoint> points) {
        NavigableMap<LocalDate, BigDecimal> series = new TreeMap<>();
        for (PricePoint point : points) {
            if (point.date() != null && point.close() != null && point.close().signum() > 0) {
                series.put(point.date(), point.close());
            }
        }
        return series;
    }
}
