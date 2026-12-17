package com.quantora.backend.marketdata.model;

import java.time.Instant;
import java.util.List;

public record CompanyStatements(
        String symbol,
        String currency,
        StatementPeriod period,
        List<StatementLine> lines,
        Instant retrievedAt
) {
    public CompanyStatements(String symbol, String currency, StatementPeriod period, List<StatementLine> lines) {
        this(symbol, currency, period, lines, null);
    }

    public CompanyStatements {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    public static CompanyStatements empty(String symbol, StatementPeriod period) {
        return new CompanyStatements(symbol, null, period, List.of());
    }
}
