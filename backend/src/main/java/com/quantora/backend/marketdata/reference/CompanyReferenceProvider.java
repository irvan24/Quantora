package com.quantora.backend.marketdata.reference;

import com.quantora.backend.marketdata.model.AssetType;

import java.time.Instant;
import java.util.List;

public interface CompanyReferenceProvider {
    List<Listing> search(String query, int limit);

    Page discover(String query, String exchange, int page, int size);

    List<Listing> lookup(List<String> symbols);

    ExactMatches resolve(String symbol);

    record ExactMatches(List<Listing> items, Instant refreshedAt) {}

    record Listing(String listingId, String cik, String symbol, String name, String exchange, boolean canOpen) {
        // The SEC dataset does not identify instrument type or trading currency.
        public AssetType getAssetType() { return AssetType.OTHER; }
        public String getCurrency() { return null; }
    }

    record Page(List<Listing> items, int page, int size, long totalItems,
                List<String> exchanges, Instant refreshedAt) {}
}
