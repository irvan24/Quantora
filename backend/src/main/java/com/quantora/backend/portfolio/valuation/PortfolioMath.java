package com.quantora.backend.portfolio.valuation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;

/** Rounding and currency rules shared by the portfolio calculations. */
public final class PortfolioMath {

    static final int MONEY_SCALE = 4;
    static final int RATIO_SCALE = 6;
    static final int PRICE_SCALE = 8;

    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");

    private PortfolioMath() {
    }

    static BigDecimal sum(List<BigDecimal> values) {
        return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal money(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** Null when either side is missing or the denominator is zero: never a guessed ratio. */
    static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.signum() == 0) {
            return null;
        }
        return numerator.divide(denominator, RATIO_SCALE, RoundingMode.HALF_UP);
    }

    /** Without exponent notation, so 10 serializes as 10 rather than 1E+1. */
    static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    /**
     * ISO code or null. Case-sensitive on purpose: minor units such as GBp or ZAc are quoted in
     * pence or cents and must not become GBP or ZAR.
     */
    public static String normalizeCurrency(String raw) {
        if (raw == null) {
            return null;
        }
        String code = raw.trim();
        return CURRENCY.matcher(code).matches() ? code : null;
    }
}
