package com.quantora.backend.marketdata;

import com.quantora.backend.marketdata.model.AnnualFigure;
import com.quantora.backend.marketdata.model.CompanyFinancials;
import com.quantora.backend.marketdata.model.FilingEvidence;
import com.quantora.backend.marketdata.model.StatementLine;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** An issuer-level read independent of a listing's price, currency or share class. */
public interface FundamentalDataProvider {
    Fundamentals load(String cik);

    record Fundamentals(String currency, CompanyFinancials summary, List<AnnualFigure> annualFigures,
                        List<StatementLine> annual, List<StatementLine> quarterly, Instant retrievedAt,
                        Map<String, List<FilingEvidence>> summaryEvidence) {}
}
