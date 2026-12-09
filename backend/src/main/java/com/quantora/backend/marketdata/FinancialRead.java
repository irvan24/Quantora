package com.quantora.backend.marketdata;

import java.time.Instant;
import java.util.List;

public final class FinancialRead {
    private FinancialRead() {}

    public record Batch<T>(String provider, Instant retrievedAt, List<T> rows) {}
    public record Identity(String symbol, String name, String exchange, String currency,
                           String sector, String industry, String description) {}
    public record Fact(String metric, String value, String currency, String unit, int scale,
                       String fiscalYear, String fiscalPeriod, String periodEnd, String reportingDate,
                       String origin, String status) {}

    public enum Metric {
        revenue("/income-statement", "revenue"),
        net_income("/income-statement", "netIncome"),
        total_assets("/balance-sheet-statement", "totalAssets"),
        total_liabilities("/balance-sheet-statement", "totalLiabilities"),
        operating_cash_flow("/cash-flow-statement", "operatingCashFlow"),
        capital_expenditure("/cash-flow-statement", "capitalExpenditure");

        public final String endpoint;
        public final String field;
        Metric(String endpoint, String field) {
            this.endpoint = endpoint;
            this.field = field;
        }
    }
}
