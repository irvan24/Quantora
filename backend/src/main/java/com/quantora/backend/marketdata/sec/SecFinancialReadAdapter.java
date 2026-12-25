package com.quantora.backend.marketdata.sec;

import com.quantora.backend.instrument.InstrumentQueries;
import com.quantora.backend.marketdata.FinancialRead;
import com.quantora.backend.marketdata.FinancialReadProvider;
import com.quantora.backend.marketdata.FundamentalDataProvider;
import com.quantora.backend.marketdata.model.AssetType;
import com.quantora.backend.marketdata.model.FilingEvidence;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.model.StatementPeriod;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

public final class SecFinancialReadAdapter implements FinancialReadProvider {
    private static final String PROVIDER = "SEC_EDGAR";

    private final CompanyReferenceProvider catalog;
    private final FundamentalDataProvider fundamentals;

    public SecFinancialReadAdapter(CompanyReferenceProvider catalog, FundamentalDataProvider fundamentals) {
        this.catalog = catalog;
        this.fundamentals = fundamentals;
    }

    @Override
    public FinancialRead.Batch<InstrumentMatch> searchListings(String query, String exchange) {
        String term = InstrumentQueries.normalize(query);
        if (term == null) return new FinancialRead.Batch<>(PROVIDER, Instant.now(), List.of());
        // Filter by exchange before applying the candidate cap, as the same symbol can
        // appear on multiple venues. Two or more results always signal ambiguity.
        var page = catalog.discover(term, exchange == null ? "" : exchange.trim().toUpperCase(Locale.ROOT), 0, 10);
        return new FinancialRead.Batch<>(PROVIDER, page.refreshedAt(), page.items().stream()
                .map(row -> new InstrumentMatch(row.symbol(), row.name(), AssetType.OTHER, row.exchange(), null, row.cik()))
                .toList());
    }

    @Override
    public FinancialRead.Batch<FinancialRead.Identity> fetchIdentity(String symbol) {
        var result = catalog.resolve(symbol);
        return new FinancialRead.Batch<>(PROVIDER, result.refreshedAt(), result.items().stream()
                .map(row -> new FinancialRead.Identity(row.symbol(), row.name(), row.exchange(), null,
                        null, null, null, row.cik())).toList());
    }

    @Override
    public FinancialRead.Batch<FinancialRead.Fact> fetchFacts(
            FinancialRead.Identity listing, StatementPeriod period, FinancialRead.Metric metric) {
        var data = fundamentals.load(listing.cik());
        String field = switch (metric) {
            case revenue -> "revenue";
            case operating_income -> "operatingIncome";
            case net_income -> "netIncome";
            case total_assets -> "totalAssets";
            case total_liabilities -> "totalLiabilities";
            case operating_cash_flow -> "operatingCashFlow";
            case capital_expenditure -> "capex";
        };
        var rows = (period == StatementPeriod.ANNUAL ? data.annual() : data.quarterly()).stream().map(line -> {
            var value = switch (metric) {
                case revenue -> line.income().revenue();
                case operating_income -> line.income().operatingIncome();
                case net_income -> line.income().netIncome();
                case total_assets -> line.balance().totalAssets();
                case total_liabilities -> line.balance().totalLiabilities();
                case operating_cash_flow -> line.cashFlow().operatingCashFlow();
                case capital_expenditure -> line.cashFlow().capex();
            };
            var filings = line.evidence().getOrDefault(field, List.of());
            boolean supported = value != null && data.currency() != null && !filings.isEmpty()
                    && filings.stream().allMatch(filing -> filing.url() != null && data.currency().equals(filing.unit()));
            return new FinancialRead.Fact(metric.name(), supported ? value.toPlainString() : null,
                    data.currency(), "currency", 1, line.fiscalYear().toString(), line.fiscalPeriod(), line.date(),
                    supported ? filings.stream().map(FilingEvidence::filed).max(String::compareTo).orElse(null) : null,
                    supported ? (filings.size() == 1 ? "reported" : "derived") : null,
                    supported ? "available" : "missing_metric", supported ? filings : List.of());
        }).toList();
        return new FinancialRead.Batch<>(PROVIDER, data.retrievedAt(), rows);
    }
}
