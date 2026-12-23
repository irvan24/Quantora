package com.quantora.backend.marketdata;

import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.CompanyStatements;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.model.LogoImage;
import com.quantora.backend.marketdata.model.MarketSnapshot;
import com.quantora.backend.marketdata.model.PricePoint;
import com.quantora.backend.marketdata.model.StatementPeriod;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * In-process cache so a company page does not hit the provider on every refresh.
 * <p>
 * Per instance: each JVM keeps its own entries, so several replicas each warm their own
 * cache and multiply provider calls. It is a {@link MarketDataClient} decorator, so a shared
 * cache (Redis) can replace it in {@code MarketDataConfiguration} without changing callers.
 */
public class CachingMarketDataClient implements MarketDataClient {

    private static final int SNAPSHOT_SESSIONS = 7;
    private static final ZoneId US_MARKET_ZONE = ZoneId.of("America/New_York");
    private static final Duration SNAPSHOT_TTL = Duration.ofMinutes(3);
    private static final Duration MISS_TTL = Duration.ofMinutes(15);
    static final Duration FAILURE_TTL = Duration.ofMinutes(1);

    private final MarketDataClient delegate;
    private final Duration hitTtl;
    private final ConcurrentHashMap<String, CacheEntry> companies = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, PriceCache> prices = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SearchCache> searches = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, StatementCache> statements = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LogoCache> logos = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Failure> failures = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, FinancialRead.Batch<InstrumentMatch>> listings = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, FinancialRead.Batch<FinancialRead.Identity>> identities = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, FinancialRead.Batch<FinancialRead.Fact>> facts = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<MarketSnapshot.Category, MarketSnapshot> snapshots = new ConcurrentHashMap<>();

    @Override
    public MarketSnapshot fetchMarketSnapshot(MarketSnapshot.Category category) {
        return snapshots.compute(category, (key, cached) -> {
            if (cached != null && cached.retrievedAt().plus(SNAPSHOT_TTL).isAfter(Instant.now())) {
                return cached;
            }
            var snapshot = guarded("market-snapshot:" + key, () -> delegate.fetchMarketSnapshot(key));
            if (snapshot.companies().isEmpty()) return snapshot;

            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                var history = snapshot.companies().stream()
                        .map(mover -> CompletableFuture.supplyAsync(() -> withDailyCloses(mover, snapshot.retrievedAt()), executor))
                        .toList();
                return new MarketSnapshot(snapshot.available(), snapshot.retrievedAt(),
                        history.stream().map(CompletableFuture::join).toList());
            }
        });
    }

    private MarketSnapshot.Mover withDailyCloses(MarketSnapshot.Mover mover, Instant retrievedAt) {
        Instant asOf = mover.quoteAt() == null ? retrievedAt : mover.quoteAt();
        LocalDate latestDate = asOf.atZone(US_MARKET_ZONE).toLocalDate();
        var bySession = new TreeMap<LocalDate, PricePoint>();
        try {
            for (var point : fetchPrices(mover.symbol())) {
                if (!point.date().isAfter(latestDate) && point.close().signum() > 0) {
                    bySession.put(point.date(), point);
                }
            }
        } catch (MarketDataUnavailableException | TooManyRequestsException ex) {
            return mover;
        }
        var dailyCloses = bySession.values().stream().skip(Math.max(0, bySession.size() - SNAPSHOT_SESSIONS)).toList();
        return new MarketSnapshot.Mover(mover.symbol(), mover.name(), mover.price(), mover.changePercent(),
                mover.quoteAt(), dailyCloses);
    }

    @Override
    public FinancialRead.Batch<InstrumentMatch> searchListings(String query) {
        return financial(listings, "listing:" + query.toLowerCase(Locale.ROOT), () -> delegate.searchListings(query));
    }

    @Override
    public FinancialRead.Batch<FinancialRead.Identity> fetchIdentity(String symbol) {
        return financial(identities, "identity:" + symbol, () -> delegate.fetchIdentity(symbol));
    }

    @Override
    public FinancialRead.Batch<FinancialRead.Fact> fetchFacts(String symbol, StatementPeriod period,
                                                              FinancialRead.Metric metric) {
        return financial(facts, "fact:" + symbol + ":" + period + ":" + metric,
                () -> delegate.fetchFacts(symbol, period, metric));
    }

    private <T> FinancialRead.Batch<T> financial(
            ConcurrentHashMap<String, FinancialRead.Batch<T>> cache, String key,
            Supplier<FinancialRead.Batch<T>> load) {
        if (cache.size() >= 2048 && !cache.containsKey(key)) {
            return guarded(key, load);
        }
        return cache.compute(key, (k, cached) -> {
            if (cached != null && cached.retrievedAt().plus(cached.rows().isEmpty() ? MISS_TTL : hitTtl)
                    .isAfter(Instant.now())) {
                return cached;
            }
            return guarded(key, load);
        });
    }

    public CachingMarketDataClient(MarketDataClient delegate, Duration hitTtl) {
        this.delegate = delegate;
        this.hitTtl = hitTtl.isZero() || hitTtl.isNegative() ? Duration.ofHours(6) : hitTtl;
    }

    @Override
    public Optional<CompanyProfile> fetchCompany(String symbol) {
        Instant now = Instant.now();
        CacheEntry cached = companies.get(symbol);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.profile();
        }
        Optional<CompanyProfile> fetched = guarded("company:" + symbol, () -> delegate.fetchCompany(symbol));
        Duration ttl = fetched.isPresent() ? hitTtl : MISS_TTL;
        companies.put(symbol, new CacheEntry(fetched, now.plus(ttl)));
        return fetched;
    }

    @Override
    public List<PricePoint> fetchPrices(String symbol) {
        Instant now = Instant.now();
        PriceCache cached = prices.get(symbol);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.points();
        }
        List<PricePoint> fetched = List.copyOf(guarded("prices:" + symbol, () -> delegate.fetchPrices(symbol)));
        Duration ttl = fetched.isEmpty() ? MISS_TTL : hitTtl;
        prices.put(symbol, new PriceCache(fetched, now.plus(ttl)));
        return fetched;
    }

    @Override
    public List<InstrumentMatch> search(String query) {
        String key = query.trim().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();
        SearchCache cached = searches.get(key);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.matches();
        }
        List<InstrumentMatch> fetched = List.copyOf(guarded("search:" + key, () -> delegate.search(query)));
        Duration ttl = fetched.isEmpty() ? MISS_TTL : hitTtl;
        searches.put(key, new SearchCache(fetched, now.plus(ttl)));
        return fetched;
    }

    @Override
    public CompanyStatements fetchStatements(String symbol, StatementPeriod period) {
        String key = symbol + ":" + period.name();
        Instant now = Instant.now();
        StatementCache cached = statements.get(key);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.statements();
        }
        CompanyStatements fetched = guarded("statements:" + key, () -> delegate.fetchStatements(symbol, period));
        Duration ttl = fetched.lines().isEmpty() ? MISS_TTL : hitTtl;
        statements.put(key, new StatementCache(fetched, now.plus(ttl)));
        return fetched;
    }

    @Override
    public Optional<LogoImage> fetchLogo(String symbol) {
        Instant now = Instant.now();
        LogoCache cached = logos.get(symbol);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.image();
        }
        String url = fetchCompany(symbol).map(CompanyProfile::logoUrl).orElse(null);
        if (url == null || url.isBlank()) {
            logos.put(symbol, new LogoCache(Optional.empty(), now.plus(MISS_TTL)));
            return Optional.empty();
        }
        try {
            Optional<LogoImage> fetched = delegate.downloadLogo(url);
            Duration ttl = fetched.isPresent() ? hitTtl : MISS_TTL;
            logos.put(symbol, new LogoCache(fetched, now.plus(ttl)));
            return fetched;
        } catch (MarketDataUnavailableException | TooManyRequestsException ex) {
            // A logo is decoration: degrade to the initial-letter mark instead of failing the page.
            return Optional.empty();
        }
    }

    /**
     * While the provider is down or rate-limiting us, repeat the failure for a short while
     * instead of sending every refresh to the provider again.
     */
    private <T> T guarded(String key, Supplier<T> call) {
        Instant now = Instant.now();
        Failure failure = failures.get(key);
        if (failure != null && failure.expiresAt().isAfter(now)) {
            throw failure.rateLimited() ? new TooManyRequestsException() : new MarketDataUnavailableException();
        }
        try {
            T result = call.get();
            failures.remove(key);
            return result;
        } catch (TooManyRequestsException ex) {
            failures.put(key, new Failure(true, now.plus(FAILURE_TTL)));
            throw ex;
        } catch (MarketDataUnavailableException ex) {
            failures.put(key, new Failure(false, now.plus(FAILURE_TTL)));
            throw ex;
        }
    }

    private record Failure(boolean rateLimited, Instant expiresAt) {
    }

    private record CacheEntry(Optional<CompanyProfile> profile, Instant expiresAt) {
    }

    private record PriceCache(List<PricePoint> points, Instant expiresAt) {
    }

    private record SearchCache(List<InstrumentMatch> matches, Instant expiresAt) {
    }

    private record StatementCache(CompanyStatements statements, Instant expiresAt) {
    }

    private record LogoCache(Optional<LogoImage> image, Instant expiresAt) {
    }
}
