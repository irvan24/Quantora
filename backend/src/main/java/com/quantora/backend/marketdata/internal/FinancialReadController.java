package com.quantora.backend.marketdata.internal;

import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.marketdata.FinancialRead;
import com.quantora.backend.marketdata.FinancialReadProvider;
import com.quantora.backend.common.exception.ServiceUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import com.quantora.backend.marketdata.model.StatementPeriod;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;

@RestController
@RequestMapping("/internal/ai/financial")
public class FinancialReadController {
    private final FinancialReadProvider market;
    private final FinancialReadGrants grants;
    private final Semaphore concurrent = new Semaphore(4);

    public FinancialReadController(@Qualifier("aiFinancialReadProvider") FinancialReadProvider market, FinancialReadGrants grants) {
        this.market = market;
        this.grants = grants;
    }

    public record Read(String query, String symbol, String exchange, String period,
                       FinancialRead.Metric metric, Integer fiscalYear, Integer limit) {}

    @PostMapping("/{operation:search|profile|statements}")
    public ResponseEntity<?> read(@PathVariable String operation,
                                  @RequestHeader(value = "X-Financial-Service-Key", required = false) String serviceKey,
                                  @RequestHeader(value = "X-Financial-Grant", required = false) String token,
                                  @RequestHeader(value = "X-Request-ID", required = false) String requestId,
                                  @RequestHeader(value = "X-Financial-Sequence", defaultValue = "0") int sequence,
                                  @RequestBody Read input) {
        if (!grants.authenticate(serviceKey) || !grants.consume(token, requestId, sequence)) return error(403, "not_authorized");
        if (!concurrent.tryAcquire()) return error(429, "rate_limited");
        try {
            if (input.exchange() != null && (input.exchange().isBlank() || !input.exchange().matches("[A-Za-z0-9 .&-]{1,24}"))) {
                return error(400, "invalid_input");
            }
            var response = operation.equals("search") ? search(input) : company(operation, input, token);
            return grants.active(token) ? response : error(403, "not_authorized");
        } catch (TooManyRequestsException ex) {
            return error(429, "rate_limited");
        } catch (ServiceUnavailableException ex) {
            return error(503, "provider_unavailable");
        } finally {
            concurrent.release();
        }
    }

    private ResponseEntity<?> search(Read input) {
        String query = input.query() == null ? "" : input.query().strip();
        int limit = input.limit() == null ? 5 : input.limit();
        if (query.length() < 2 || query.length() > 64 || query.chars().anyMatch(Character::isISOControl)
                || limit < 1 || limit > 5) {
            return error(400, "invalid_input");
        }
        var batch = market.searchListings(query, input.exchange());
        var candidates = batch.rows();
        return ok(batch, candidates.isEmpty() ? "not_found" : candidates.size() > 1 ? "ambiguous_listing" : "available",
                candidates.stream().limit(limit).toList());
    }

    private ResponseEntity<?> company(String operation, Read input, String token) {
        String symbol = input.symbol() == null ? "" : input.symbol().strip().toUpperCase(Locale.ROOT);
        if (!symbol.matches("[A-Z0-9][A-Z0-9.\\-]{0,19}")) return error(400, "invalid_input");
        boolean statements = operation.equals("statements");
        int limit = input.limit() == null ? 3 : input.limit();
        if (statements && (!Set.of("annual", "quarterly").contains(Objects.toString(input.period(), ""))
                || limit < 1 || limit > 3 || input.metric() == null
                || (input.fiscalYear() != null && (input.fiscalYear() < 1900 || input.fiscalYear() > 2200)))) {
            return error(400, "invalid_period_or_metric");
        }
        var identity = market.fetchIdentity(symbol);
        var matches = identity.rows().stream().filter(row -> symbol.equals(row.symbol())
                && exchangeMatches(input, row.exchange())).toList();
        if (matches.isEmpty()) return error(404, "not_found");
        if (matches.size() != 1 || (statements && matches.getFirst().cik() == null && identity.rows().size() != 1)) return error(409, "ambiguous_listing");
        if (!statements) return ok(identity, "available", matches.getFirst());

        if (!grants.active(token)) return error(403, "not_authorized");
        var batch = market.fetchFacts(matches.getFirst(), StatementPeriod.parse(input.period()), input.metric());
        var facts = batch.rows().stream()
                .filter(row -> input.fiscalYear() == null || input.fiscalYear().toString().equals(row.fiscalYear()))
                .sorted(Comparator.comparing(FinancialRead.Fact::periodEnd,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        long periods = facts.stream().map(row -> List.of(Objects.toString(row.fiscalPeriod(), ""),
                row.fiscalYear() != null ? row.fiscalYear() : Objects.toString(row.periodEnd(), "")))
                .distinct().count();
        if (periods < facts.size()) return error(409, "ambiguous_period");
        var company = matches.getFirst();
        var selected = facts.stream().limit(limit).toList();
        String status = selected.stream().allMatch(row -> row.value() == null) ? "missing_metric" : "available";
        return ok(batch, status, new StatementResult(company.symbol(),
                new Listing(company.name(), company.exchange(), company.cik() == null ? company.currency() : selected.stream()
                        .map(FinancialRead.Fact::currency).filter(Objects::nonNull).findFirst().orElse(null), company.cik()), input.period(), selected));
    }

    public record Listing(String name, String exchange, String currency, String cik) {}
    public record StatementResult(String symbol, Listing listing, String period, List<FinancialRead.Fact> facts) {}

    private static boolean exchangeMatches(Read input, String exchange) {
        return input.exchange() == null || input.exchange().equalsIgnoreCase(exchange);
    }

    private static ResponseEntity<?> ok(FinancialRead.Batch<?> batch, String status, Object data) {
        if (batch.retrievedAt().plus(Duration.ofHours(24)).isBefore(Instant.now())) status = "stale_data";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                Map.of("status", status, "provider", batch.provider(), "retrievedAt", batch.retrievedAt(), "data", data));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalidRequest() {
        return error(400, "invalid_input");
    }

    private static ResponseEntity<?> error(int status, String code) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("error", code));
    }
}
