package com.quantora.backend.marketdata.model;

public record InstrumentMatch(
        String symbol,
        String name,
        AssetType assetType,
        String exchange,
        String currency,
        String cik
) {
    public InstrumentMatch(String symbol, String name, AssetType assetType, String exchange, String currency) {
        this(symbol, name, assetType, exchange, currency, null);
    }
}
