package com.quantora.backend.marketdata.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public record CompanyProfile(
        String symbol,
        String name,
        AssetType assetType,
        String exchange,
        String currency,
        String country,
        String sector,
        String industry,
        String website,
        String logoUrl,
        String summary,
        Integer employees,
        String ceo,
        String ipoDate,
        CompanyQuote quote,
        CompanyFinancials financials,
        List<AnnualFigure> annuals,
        Map<String, List<FilingEvidence>> financialEvidence,
        Instant financialRetrievedAt
) {
    public CompanyProfile(String symbol, String name, AssetType assetType, String exchange, String currency,
                          String country, String sector, String industry, String website, String logoUrl,
                          String summary, Integer employees, String ceo, String ipoDate, CompanyQuote quote,
                          CompanyFinancials financials, List<AnnualFigure> annuals) {
        this(symbol, name, assetType, exchange, currency, country, sector, industry, website, logoUrl, summary,
                employees, ceo, ipoDate, quote, financials, annuals, Map.of(), null);
    }

    public CompanyProfile {
        annuals = annuals == null ? List.of() : List.copyOf(annuals);
    }
}
