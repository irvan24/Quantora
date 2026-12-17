package com.quantora.backend.instrument.service;

import com.quantora.backend.instrument.InstrumentQueries;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.ServiceUnavailableException;
import com.quantora.backend.marketdata.FundamentalDataProvider;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.marketdata.model.AssetType;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.instrument.exception.InstrumentNotFoundException;
import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.MarketDataUnavailableException;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.CompanyStatements;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.model.LogoImage;
import com.quantora.backend.marketdata.model.PricePoint;
import com.quantora.backend.marketdata.model.StatementPeriod;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;
import java.util.Optional;

@Service
public class InstrumentService {

    private final MarketDataClient marketDataClient;

    private final CompanyReferenceProvider catalog;
    private final FundamentalDataProvider secFundamentals;

    public InstrumentService(MarketDataClient marketDataClient, CompanyReferenceProvider catalog,
                             ObjectProvider<FundamentalDataProvider> fundamentals,
                             @Value("${sapio.fundamentals.provider:legacy}") String provider) {
        this.marketDataClient = marketDataClient;
        this.catalog = catalog;
        this.secFundamentals = switch (provider) {
            case "legacy" -> null;
            case "sec" -> fundamentals.getObject();
            default -> throw new IllegalArgumentException("Unknown fundamentals provider: " + provider);
        };
    }

    private CompanyReferenceProvider.Listing resolveSecListing(String symbol) {
        var matches = catalog.lookup(List.of(symbol));
        if (matches.isEmpty()) throw new InstrumentNotFoundException(symbol);
        if (matches.size() != 1 || !matches.getFirst().canOpen()) {
            throw new ConflictException("This ticker identifies more than one listing.");
        }
        return matches.getFirst();
    }

    public CompanyProfile getBySymbol(String rawSymbol) {
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        if (secFundamentals != null) {
            var listing = resolveSecListing(symbol);
            FundamentalDataProvider.Fundamentals data;
            try {
                data = secFundamentals.load(listing.cik());
            } catch (ServiceUnavailableException ex) {
                data = null;
            }
            return new CompanyProfile(symbol, listing.name(), AssetType.OTHER, listing.exchange(),
                    data == null ? null : data.currency(), null, null, null, null, null, null, null, null, null,
                    null, data == null ? null : data.summary(), data == null ? List.of() : data.annualFigures(),
                    data == null ? java.util.Map.of() : data.summaryEvidence(), data == null ? null : data.retrievedAt());
        }
        return marketDataClient.fetchCompany(symbol)
                .or(() -> primaryListing(symbol))
                .orElseThrow(() -> new InstrumentNotFoundException(symbol));
    }

    public CompanyStatements statements(String rawSymbol, String rawPeriod) {
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        var period = StatementPeriod.parse(rawPeriod);
        if (secFundamentals != null) {
            var data = secFundamentals.load(resolveSecListing(symbol).cik());
            return new CompanyStatements(symbol, data.currency(), period,
                    period == StatementPeriod.ANNUAL ? data.annual() : data.quarterly(), data.retrievedAt());
        }
        return marketDataClient.fetchStatements(symbol, period);
    }

    public Optional<LogoImage> logo(String rawSymbol) {
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        if (secFundamentals != null) return Optional.empty();
        try {
            return marketDataClient.fetchLogo(symbol);
        } catch (MarketDataUnavailableException ex) {
            return Optional.empty();
        }
    }

    public List<PricePoint> prices(String rawSymbol) {
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        return secFundamentals == null ? marketDataClient.fetchPrices(symbol) : List.of();
    }

    public List<InstrumentMatch> search(String rawQuery) {
        String query = InstrumentQueries.normalize(rawQuery);
        if (query == null) {
            return List.of();
        }
        return marketDataClient.search(query).stream()
                .filter(match -> InstrumentSymbols.isValid(match.symbol()))
                .limit(InstrumentQueries.MAX_RESULTS)
                .toList();
    }

    private Optional<CompanyProfile> primaryListing(String symbol) {
        List<InstrumentMatch> matches = marketDataClient.search(symbol);
        Optional<CompanyProfile> fromSymbol = firstFetchable(symbol, matches);
        if (fromSymbol.isPresent()) {
            return fromSymbol;
        }
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        String name = matches.getFirst().name();
        if (name == null || name.length() < InstrumentQueries.MIN_LENGTH) {
            return Optional.empty();
        }
        return firstFetchable(symbol, marketDataClient.search(name));
    }

    private Optional<CompanyProfile> firstFetchable(String requested, List<InstrumentMatch> matches) {
        return matches.stream()
                .map(InstrumentMatch::symbol)
                .filter(candidate -> !candidate.equalsIgnoreCase(requested))
                .limit(3)
                .map(marketDataClient::fetchCompany)
                .flatMap(Optional::stream)
                .findFirst();
    }
}
