package com.quantora.backend.marketdata.fmp;

import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.FinancialRead;
import com.quantora.backend.marketdata.MarketDataUnavailableException;
import com.quantora.backend.marketdata.model.CompanyProfile;
import com.quantora.backend.marketdata.model.CompanyStatements;
import com.quantora.backend.marketdata.model.InstrumentMatch;
import com.quantora.backend.marketdata.model.LogoImage;
import com.quantora.backend.marketdata.model.MarketSnapshot;
import com.quantora.backend.marketdata.model.PricePoint;
import com.quantora.backend.marketdata.model.StatementPeriod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

/**
 * Financial Modeling Prep adapter. Keep FMP URLs, field names and errors inside this package.
 */
public class FmpMarketDataClient implements MarketDataClient {

    private static final Logger log = LoggerFactory.getLogger(FmpMarketDataClient.class);
    private static final int SEARCH_LIMIT = 8;
    private static final int MAX_LOGO_BYTES = 1_000_000;

    private final RestClient restClient;
    private final String apiKey;
    private final ObjectMapper objectMapper;

    public FmpMarketDataClient(RestClient restClient, String apiKey, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.apiKey = apiKey;
        this.objectMapper = objectMapper;
    }

    private final java.util.concurrent.Semaphore inFlight = new java.util.concurrent.Semaphore(12);
    private int requests;
    private long blockedUntil = System.nanoTime();
    private long windowStarted = System.nanoTime();
    private int requestsPerMinute = 240;

    public FmpMarketDataClient withRequestLimit(int limit) {
        if (limit < 1) throw new IllegalArgumentException("Invalid FMP request limit");
        requestsPerMinute = limit;
        return this;
    }

    private synchronized void countRequest() {
        long now = System.nanoTime();
        if (now - windowStarted >= java.util.concurrent.TimeUnit.MINUTES.toNanos(1)) {
            windowStarted = now;
            requests = 0;
        }
        if (now - blockedUntil < 0 || requests >= requestsPerMinute) {
            throw new TooManyRequestsException("Too many requests. Please try again later.", 60);
        }
        requests++;
    }

    private synchronized void backOff() {
        blockedUntil = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(1);
    }

    @Override
    public MarketSnapshot fetchMarketSnapshot(MarketSnapshot.Category category) {
        String endpoint = switch (category) {
            case MOST_ACTIVE -> "/most-actives";
            case GAINERS -> "/biggest-gainers";
            case LOSERS -> "/biggest-losers";
        };
        var ranked = strict(endpoint).stream().limit(4).toList();
        if (ranked.stream().anyMatch(row -> FmpJson.text(row, "symbol") == null)) {
            throw new MarketDataUnavailableException();
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var movers = ranked.stream().map(row -> executor.submit(() -> snapshotMover(row))).toList();
            var companies = movers.stream().map(FmpMarketDataClient::get).toList();
            return new MarketSnapshot(true, Instant.now(), companies);
        }
    }

    private MarketSnapshot.Mover snapshotMover(JsonNode ranked) {
        String symbol = FmpJson.text(ranked, "symbol");
        String name = Optional.ofNullable(FmpJson.text(ranked, "name")).orElse(symbol);
        BigDecimal rankedPrice = FmpJson.decimal(ranked, "price");
        BigDecimal rankedChange = FmpJson.decimal(ranked, "changesPercentage", "changePercentage");
        try {
            var quote = strict("/quote", "symbol", symbol).stream()
                    .filter(row -> symbol.equalsIgnoreCase(FmpJson.text(row, "symbol"))).findFirst().orElse(null);
            if (quote != null) {
                BigDecimal price = FmpJson.decimal(quote, "price");
                BigDecimal change = FmpJson.decimal(quote, "changePercentage", "changesPercentage");
                long timestamp = quote.path("timestamp").asLong(0);
                if (price != null && change != null && timestamp > 0) {
                    Instant quoteAt = Instant.ofEpochSecond(timestamp);
                    return new MarketSnapshot.Mover(symbol, name, price, change, quoteAt, List.of());
                }
            }
        } catch (MarketDataUnavailableException | TooManyRequestsException ex) {
            // The ranked feed still supplies a price and change, without a trade timestamp.
        }
        return new MarketSnapshot.Mover(symbol, name, rankedPrice, rankedChange, null, List.of());
    }

    @Override
    public FinancialRead.Batch<InstrumentMatch> searchListings(String query) {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var names = executor.submit(() -> getJson(true, "/search-name", "query", query, "limit", "10"));
            var symbols = executor.submit(() -> getJson(true, "/search-symbol", "query", query, "limit", "10"));
            return batch(FmpCompanyMapper.matches(get(names).orElseThrow(), get(symbols).orElseThrow(), query, 10, true));
        }
    }

    @Override
    public FinancialRead.Batch<FinancialRead.Identity> fetchIdentity(String symbol) {
        var rows = strict("/profile", "symbol", symbol).stream()
                .filter(row -> symbol.equalsIgnoreCase(FmpJson.text(row, "symbol")))
                .map(row -> new FinancialRead.Identity(symbol, FmpJson.text(row, "companyName"),
                        FmpJson.text(row, "exchangeShortName", "exchange"), FmpJson.text(row, "currency"),
                        FmpJson.text(row, "sector"), FmpJson.text(row, "industry"),
                        bounded(FmpJson.text(row, "description"))))
                .toList();
        return batch(rows);
    }

    @Override
    public FinancialRead.Batch<FinancialRead.Fact> fetchFacts(
            String symbol, StatementPeriod period, FinancialRead.Metric metric) {
        String endpoint = switch (metric) {
            case revenue, operating_income, net_income -> "/income-statement";
            case total_assets, total_liabilities -> "/balance-sheet-statement";
            case operating_cash_flow, capital_expenditure -> "/cash-flow-statement";
        };
        String field = switch (metric) {
            case revenue -> "revenue";
            case operating_income -> "operatingIncome";
            case net_income -> "netIncome";
            case total_assets -> "totalAssets";
            case total_liabilities -> "totalLiabilities";
            case operating_cash_flow -> "operatingCashFlow";
            case capital_expenditure -> "capitalExpenditure";
        };
        var rows = strict(endpoint, "symbol", symbol, "period", period.providerValue(), "limit", "10")
                .stream()
                .filter(row -> symbol.equalsIgnoreCase(FmpJson.text(row, "symbol")))
                .filter(row -> {
                    String label = FmpJson.text(row, "period");
                    return period.providerValue().equals("annual") ? "FY".equals(label)
                            : label != null && label.matches("Q[1-4]");
                })
                .map(row -> {
                    JsonNode node = row.path(field);
                    String value = node.isNumber() ? node.decimalValue().toPlainString() : null;
                    return new FinancialRead.Fact(metric.name(), value, FmpJson.text(row, "reportedCurrency"),
                            "currency", 1, FmpJson.text(row, "fiscalYear"), FmpJson.text(row, "period"),
                            FmpJson.text(row, "date"), FmpJson.text(row, "filingDate", "fillingDate"),
                            "provider_reported", value == null ? "missing_metric" : "available");
                }).toList();
        return batch(rows);
    }

    private List<JsonNode> strict(String path, String... query) {
        return FmpCompanyMapper.asList(getJson(true, path, query).orElseThrow());
    }

    private static <T> FinancialRead.Batch<T> batch(List<T> rows) {
        return new FinancialRead.Batch<>("FMP", Instant.now(), rows);
    }

    private static String bounded(String description) {
        return description == null ? null : description.substring(0, Math.min(800, description.length()));
    }

    @Override
    public Optional<CompanyProfile> fetchCompany(String symbol) {
        Optional<JsonNode> profile = getJson("/profile", "symbol", symbol);
        JsonNode profileNode = FmpCompanyMapper.exactProfile(FmpCompanyMapper.asList(profile.orElse(null)), symbol);
        if (profileNode == null) {
            return Optional.empty();
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var income = executor.submit(fetch("/income-statement", symbol, "period", "annual", "limit", "5"));
            var cash = executor.submit(fetch("/cash-flow-statement", symbol, "period", "annual", "limit", "5"));
            var balance = executor.submit(fetch("/balance-sheet-statement", symbol, "period", "annual", "limit", "1"));
            var ratios = executor.submit(fetch("/ratios-ttm", symbol));
            var metrics = executor.submit(fetch("/key-metrics-ttm", symbol));
            return Optional.of(FmpCompanyMapper.map(
                    profileNode,
                    FmpCompanyMapper.annualRows(FmpCompanyMapper.rowsFor(get(income).orElse(null), symbol)),
                    FmpCompanyMapper.annualRows(FmpCompanyMapper.rowsFor(get(cash).orElse(null), symbol)),
                    FmpCompanyMapper.exactAnnualRow(get(balance).orElse(null), symbol),
                    FmpCompanyMapper.exactRow(get(ratios).orElse(null), symbol),
                    FmpCompanyMapper.exactRow(get(metrics).orElse(null), symbol),
                    Instant.now()
            ));
        }
    }

    @Override
    public List<PricePoint> fetchPrices(String symbol) {
        LocalDate from = LocalDate.now().minusYears(5);
        Optional<JsonNode> payload = getJson(
                "/historical-price-eod/light",
                "symbol",
                symbol,
                "from",
                from.toString()
        );
        return payload.map(FmpCompanyMapper::prices).orElse(List.of());
    }

    @Override
    public CompanyStatements fetchStatements(String symbol, StatementPeriod period) {
        String filing = period.providerValue();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var income = executor.submit(() -> filings("/income-statement", symbol, filing));
            var balance = executor.submit(() -> filings("/balance-sheet-statement", symbol, filing));
            var cash = executor.submit(() -> filings("/cash-flow-statement", symbol, filing));
            return FmpCompanyMapper.statements(
                    symbol,
                    period,
                    get(income).orElse(null),
                    get(balance).orElse(null),
                    get(cash).orElse(null)
            );
        }
    }

    /**
     * Some plans reject a long history with HTTP 402 and an empty body. Ask for the
     * useful window first, then the shorter one the current key is known to allow.
     */
    private Optional<JsonNode> filings(String path, String symbol, String filing) {
        Optional<JsonNode> extended = getJson(path, "symbol", symbol, "period", filing, "limit", "10");
        if (extended.isPresent() && !extended.get().isEmpty()) {
            return extended;
        }
        return getJson(path, "symbol", symbol, "period", filing, "limit", "5");
    }

    @Override
    public Optional<LogoImage> downloadLogo(String url) {
        if (url == null || url.isBlank()) {
            return Optional.empty();
        }
        try {
            return restClient.get()
                    .uri(URI.create(url))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isError()) {
                            return Optional.empty();
                        }
                        byte[] bytes = response.getBody().readNBytes(MAX_LOGO_BYTES + 1);
                        if (bytes.length == 0 || bytes.length > MAX_LOGO_BYTES) {
                            return Optional.empty();
                        }
                        String type = response.getHeaders().getContentType() != null
                                ? response.getHeaders().getContentType().toString()
                                : "image/png";
                        if (!type.startsWith("image/")) {
                            return Optional.empty();
                        }
                        return Optional.of(new LogoImage(bytes, type));
                    });
        } catch (RestClientException ex) {
            log.warn("market-data.logo-fetch-failed");
            return Optional.empty();
        }
    }

    @Override
    public List<InstrumentMatch> search(String query) {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var byName = executor.submit(() -> getJson("/search-name", "query", query, "limit", "10"));
            var bySymbol = executor.submit(() -> getJson("/search-symbol", "query", query, "limit", "10"));
            return FmpCompanyMapper.matches(
                    get(byName).orElse(null),
                    get(bySymbol).orElse(null),
                    query,
                    SEARCH_LIMIT
            );
        }
    }

    private Callable<Optional<JsonNode>> fetch(String path, String symbol, String... extraQuery) {
        String[] query = new String[extraQuery.length + 2];
        query[0] = "symbol";
        query[1] = symbol;
        System.arraycopy(extraQuery, 0, query, 2, extraQuery.length);
        return () -> getJson(path, query);
    }

    private static <T> T get(java.util.concurrent.Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MarketDataUnavailableException(ex);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new MarketDataUnavailableException(ex);
        }
    }

    private Optional<JsonNode> getJson(String path, String... extraQuery) {
        return getJson(false, path, extraQuery);
    }

    private Optional<JsonNode> getJson(boolean strict, String path, String... extraQuery) {
        if (!inFlight.tryAcquire()) throw new TooManyRequestsException();
        try {
            countRequest();
            return restClient.get()
                    .uri(uriBuilder -> {
                        uriBuilder.path(path).queryParam("apikey", apiKey);
                        for (int i = 0; i + 1 < extraQuery.length; i += 2) {
                            uriBuilder.queryParam(extraQuery[i], extraQuery[i + 1]);
                        }
                        return uriBuilder.build();
                    })
                    .exchange((request, response) -> {
                        HttpStatusCode status = response.getStatusCode();
                        if (status.value() == 401 || status.value() == 403) {
                            log.error("market-data.provider-auth-failed");
                            throw new MarketDataUnavailableException();
                        }
                        if (status.value() == 429) {
                            backOff();
                            throw new TooManyRequestsException();
                        }
                        if (status.isError()) {
                            log.warn("market-data.provider-http status={} path={}", status.value(), path);
                            if (strict) throw new MarketDataUnavailableException();
                            return Optional.empty();
                        }
                        try {
                            byte[] bytes = strict ? response.getBody().readNBytes(524_289)
                                    : response.getBody().readAllBytes();
                            if (strict && bytes.length > 524_288) throw new MarketDataUnavailableException();
                            JsonNode payload = strict
                                    ? objectMapper.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                                            .readTree(bytes)
                                    : objectMapper.readTree(bytes);
                            if (strict && (payload == null || !payload.isArray()
                                    || FmpCompanyMapper.asList(payload).stream().anyMatch(row ->
                                    !row.isObject() || row.has("Error Message") || row.has("error")))) {
                                throw new MarketDataUnavailableException();
                            }
                            return Optional.ofNullable(payload);
                        } catch (IOException | JacksonException ex) {
                            throw new MarketDataUnavailableException();
                        }
                    });
        } catch (MarketDataUnavailableException | TooManyRequestsException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw new MarketDataUnavailableException();
        } finally {
            inFlight.release();
        }
    }
}
