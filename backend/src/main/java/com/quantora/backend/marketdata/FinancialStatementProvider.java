package com.quantora.backend.marketdata;

import com.quantora.backend.marketdata.model.CompanyStatements;
import com.quantora.backend.marketdata.model.StatementPeriod;

public interface FinancialStatementProvider {
    default CompanyStatements fetchStatements(String symbol, StatementPeriod period) {
        return CompanyStatements.empty(symbol, period);
    }
}
