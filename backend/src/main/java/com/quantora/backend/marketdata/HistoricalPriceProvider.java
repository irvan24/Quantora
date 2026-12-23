package com.quantora.backend.marketdata;

import com.quantora.backend.marketdata.model.PricePoint;

import java.util.List;

public interface HistoricalPriceProvider {
    default List<PricePoint> fetchPrices(String symbol) {
        return List.of();
    }
}
