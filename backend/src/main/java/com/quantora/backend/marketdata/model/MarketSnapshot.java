package com.quantora.backend.marketdata.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record MarketSnapshot(boolean available, Instant retrievedAt, List<Mover> companies) {
    public enum Category {
        MOST_ACTIVE, GAINERS, LOSERS
    }

    public record Mover(String symbol, String name, BigDecimal price, BigDecimal changePercent,
                        Instant quoteAt, List<PricePoint> dailyCloses) {
    }
}
