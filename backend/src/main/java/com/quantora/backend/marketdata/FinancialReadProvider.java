package com.quantora.backend.marketdata;

import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.model.StatementPeriod;

public interface FinancialReadProvider {
    default FinancialRead.Batch<InstrumentMatch> searchListings(String query) {
        throw new MarketDataUnavailableException();
    }

    default FinancialRead.Batch<InstrumentMatch> searchListings(String query, String exchange) {
        var batch = searchListings(query);
        return new FinancialRead.Batch<>(batch.provider(), batch.retrievedAt(), batch.rows().stream()
                .filter(row -> exchange == null || exchange.equalsIgnoreCase(row.exchange())).toList());
    }

    default FinancialRead.Batch<FinancialRead.Identity> fetchIdentity(String symbol) {
        throw new MarketDataUnavailableException();
    }

    default FinancialRead.Batch<FinancialRead.Fact> fetchFacts(
            String symbol, StatementPeriod period, FinancialRead.Metric metric) {
        throw new MarketDataUnavailableException();
    }

    default FinancialRead.Batch<FinancialRead.Fact> fetchFacts(
            FinancialRead.Identity listing, StatementPeriod period, FinancialRead.Metric metric) {
        return fetchFacts(listing.symbol(), period, metric);
    }
}
