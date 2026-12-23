package com.quantora.backend.marketdata.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record StatementLine(
        String date,
        String fiscalPeriod,
        Integer fiscalYear,
        String label,
        String shortLabel,
        IncomeStatement income,
        BalanceSheet balance,
        CashFlowStatement cashFlow,
        BigDecimal sharesOutstanding,
        Map<String, List<FilingEvidence>> evidence
) {
    public StatementLine(String date, String fiscalPeriod, Integer fiscalYear, String label, String shortLabel,
                         IncomeStatement income, BalanceSheet balance, CashFlowStatement cashFlow) {
        this(date, fiscalPeriod, fiscalYear, label, shortLabel, income, balance, cashFlow, null, Map.of());
    }
}
