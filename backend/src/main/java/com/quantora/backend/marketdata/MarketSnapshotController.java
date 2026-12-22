package com.quantora.backend.marketdata;

import com.quantora.backend.marketdata.model.MarketSnapshot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
class MarketSnapshotController {
    private final MarketDataClient marketData;
    private final boolean displayLicensed;

    MarketSnapshotController(MarketDataClient marketData,
                             @Value("${FMP_MARKET_SNAPSHOT_DISPLAY_LICENSED:false}") boolean displayLicensed) {
        this.marketData = marketData;
        this.displayLicensed = displayLicensed;
    }

    @GetMapping("/api/market/snapshot")
    MarketSnapshot snapshot(@RequestParam MarketSnapshot.Category category) {
        return displayLicensed
                ? marketData.fetchMarketSnapshot(category)
                : new MarketSnapshot(false, null, List.of());
    }
}
