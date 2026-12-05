package com.quantora.backend.portfolio.valuation;

import com.quantora.backend.portfolio.entity.PortfolioHolding;
import com.quantora.backend.portfolio.exception.HoldingTooLargeException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** Adding to an existing position: shares add up and the price becomes the share-weighted average. */
public final class HoldingMerge {

    static final BigDecimal MAX_SHARES = new BigDecimal("1000000000000");

    private HoldingMerge() {
    }

    public static void apply(PortfolioHolding holding, BigDecimal addedShares, BigDecimal price, LocalDate purchaseDate) {
        BigDecimal shares = holding.getShares().add(addedShares);
        if (shares.compareTo(MAX_SHARES) >= 0) {
            throw new HoldingTooLargeException();
        }
        BigDecimal cost = holding.getShares().multiply(holding.getAveragePrice()).add(addedShares.multiply(price));
        holding.setShares(shares);
        holding.setAveragePrice(cost.divide(shares, PortfolioMath.PRICE_SCALE, RoundingMode.HALF_UP));
        holding.setPurchaseDate(earliest(holding.getPurchaseDate(), purchaseDate));
    }

    private static LocalDate earliest(LocalDate current, LocalDate incoming) {
        if (current == null) {
            return incoming;
        }
        if (incoming == null) {
            return current;
        }
        return incoming.isBefore(current) ? incoming : current;
    }
}
