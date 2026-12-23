package com.quantora.backend.instrument.service;

import com.quantora.backend.instrument.exception.InstrumentNotFoundException;
import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.model.AssetType;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InstrumentServiceTest {

    private static final CompanyReferenceProvider UNUSED_CATALOG = new CompanyReferenceProvider() {
        @Override
        public List<Listing> search(String query, int limit) {
            return List.of();
        }

        @Override
        public Page discover(String query, String exchange, int page, int size) {
            return new Page(List.of(), page, size, 0, List.of(), null);
        }

        @Override
        public List<Listing> lookup(List<String> symbols) {
            return List.of();
        }

        @Override
        public ExactMatches resolve(String symbol) {
            return new ExactMatches(List.of(), null);
        }
    };

    @Test
    void missingExactProfileDoesNotReturnAnotherIssuer() {
        MarketDataClient market = new MarketDataClient() {
            @Override
            public Optional<CompanyProfile> fetchCompany(String symbol) {
                if ("AAPL".equals(symbol)) {
                    return Optional.empty();
                }
                return Optional.of(profile(symbol, "Other Issuer"));
            }

            @Override
            public List<InstrumentMatch> search(String query) {
                return List.of(new InstrumentMatch("MSFT", "Microsoft", AssetType.STOCK, "NASDAQ", "USD"));
            }
        };
        InstrumentService service = new InstrumentService(market, UNUSED_CATALOG, null, "legacy");

        assertThatThrownBy(() -> service.getBySymbol("AAPL"))
                .isInstanceOf(InstrumentNotFoundException.class);
    }

    @Test
    void rejectsAProfileWhoseSymbolDoesNotMatchTheRequest() {
        MarketDataClient market = new MarketDataClient() {
            @Override
            public Optional<CompanyProfile> fetchCompany(String symbol) {
                return Optional.of(profile("MSFT", "Microsoft"));
            }
        };
        InstrumentService service = new InstrumentService(market, UNUSED_CATALOG, null, "legacy");

        assertThatThrownBy(() -> service.getBySymbol("AAPL"))
                .isInstanceOf(InstrumentNotFoundException.class);
    }

    @Test
    void returnsTheExactRequestedListing() {
        MarketDataClient market = new MarketDataClient() {
            @Override
            public Optional<CompanyProfile> fetchCompany(String symbol) {
                return Optional.of(profile(symbol, "Apple Inc."));
            }
        };
        InstrumentService service = new InstrumentService(market, UNUSED_CATALOG, null, "legacy");

        assertThat(service.getBySymbol("aapl").symbol()).isEqualTo("AAPL");
        assertThat(service.getBySymbol("aapl").name()).isEqualTo("Apple Inc.");
    }

    private static CompanyProfile profile(String symbol, String name) {
        return new CompanyProfile(
                symbol, name, AssetType.STOCK, "NASDAQ", "USD", "US", null, null, null, null, null,
                null, null, null, null, null, List.of());
    }
}
