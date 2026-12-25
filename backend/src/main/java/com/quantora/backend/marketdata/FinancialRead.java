package com.quantora.backend.marketdata;

import com.quantora.backend.marketdata.model.FilingEvidence;

import java.time.Instant;
import java.util.List;

public final class FinancialRead {
    private FinancialRead() {}

    public record Batch<T>(String provider, Instant retrievedAt, List<T> rows) {}
    public record Identity(String symbol, String name, String exchange, String currency,
                           String sector, String industry, String description, String cik) {
        public Identity(String symbol, String name, String exchange, String currency,
                        String sector, String industry, String description) {
            this(symbol, name, exchange, currency, sector, industry, description, null);
        }
    }

    public record Fact(String metric, String value, String currency, String unit, int scale,
                       String fiscalYear, String fiscalPeriod, String periodEnd, String reportingDate,
                       String origin, String status, List<FilingEvidence> filings) {
        public Fact(String metric, String value, String currency, String unit, int scale, String fiscalYear,
                    String fiscalPeriod, String periodEnd, String reportingDate, String origin, String status) {
            this(metric, value, currency, unit, scale, fiscalYear, fiscalPeriod, periodEnd, reportingDate, origin, status, List.of());
        }
    }

    public enum Metric { revenue, operating_income, net_income, total_assets, total_liabilities, operating_cash_flow, capital_expenditure }
}
