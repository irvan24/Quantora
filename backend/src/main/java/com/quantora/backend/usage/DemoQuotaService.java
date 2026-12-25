package com.quantora.backend.usage;

import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.config.PublicDemoProperties;
import com.quantora.backend.security.ratelimit.ClientAddress;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.event.AccountDeletedEvent;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

/**
 * Cumulative public-demo caps keyed by client IP and by the whole deployment.
 * A new guest account does not reset these counters.
 */
@Service
public class DemoQuotaService {

    static final String SCOPE_IP = "ip";
    static final String SCOPE_GLOBAL = "global";
    static final String GLOBAL_KEY = "*";
    static final String SESSION_OPERATION = "DEMO_SESSION";

    private final PublicDemoProperties demo;
    private final DemoQuotaCounterRepository counters;
    private final DemoQuotaLedgerRepository ledger;

    public DemoQuotaService(
            PublicDemoProperties demo,
            DemoQuotaCounterRepository counters,
            DemoQuotaLedgerRepository ledger
    ) {
        this.demo = demo;
        this.counters = counters;
        this.ledger = ledger;
    }

    @Transactional
    public void consumeNewSession(String clientIp) {
        if (!demo.enabled()) {
            return;
        }
        consumeScope(SCOPE_IP, normalizeIp(clientIp), SESSION_OPERATION, dayStart(), demo.sessionsPerIpPerDay(),
                "Too many demo sessions from this network. Please try again later.");
        consumeScope(SCOPE_GLOBAL, GLOBAL_KEY, SESSION_OPERATION, dayStart(), demo.sessionsGlobalPerDay(),
                "The public demo has reached its session limit. Please try again later.");
    }

    @Transactional
    public void consume(User user, UsageOperation operation, String idempotencyKey) {
        if (!demo.enabled() || user == null || !user.isAnonymous()) {
            return;
        }
        if (ledger.existsByUserIdAndOperationAndIdempotencyKey(user.getId(), operation.name(), idempotencyKey)) {
            return;
        }
        LocalDate period = periodStart(operation);
        consumeScope(SCOPE_IP, ipOf(user), operation.name(), period, demo.ipLimit(operation.name()),
                limitMessage(operation));
        consumeScope(SCOPE_GLOBAL, GLOBAL_KEY, operation.name(), period, demo.globalLimit(operation.name()),
                "The public demo has reached its usage limit. Please try again later.");
        try {
            ledger.saveAndFlush(new DemoQuotaLedgerEntry(
                    user.getId(), operation.name(), idempotencyKey, period, Instant.now()));
        } catch (DataIntegrityViolationException duplicate) {
            // A concurrent retry already counted this request.
        }
    }

    @Transactional
    public void recordOrSkip(User user, UsageOperation operation, String idempotencyKey) {
        if (!demo.enabled() || user == null || !user.isAnonymous()) {
            return;
        }
        if (ledger.existsByUserIdAndOperationAndIdempotencyKey(user.getId(), operation.name(), idempotencyKey)) {
            return;
        }
        LocalDate period = periodStart(operation);
        if (remaining(SCOPE_IP, ipOf(user), operation.name(), period, demo.ipLimit(operation.name())) <= 0
                || remaining(SCOPE_GLOBAL, GLOBAL_KEY, operation.name(), period, demo.globalLimit(operation.name())) <= 0) {
            return;
        }
        increment(SCOPE_IP, ipOf(user), operation.name(), period);
        increment(SCOPE_GLOBAL, GLOBAL_KEY, operation.name(), period);
        try {
            ledger.saveAndFlush(new DemoQuotaLedgerEntry(
                    user.getId(), operation.name(), idempotencyKey, period, Instant.now()));
        } catch (DataIntegrityViolationException duplicate) {
            // Concurrent retry.
        }
    }

    @Transactional(readOnly = true)
    public int remaining(User user, UsageOperation operation) {
        if (!demo.enabled() || user == null || !user.isAnonymous()) {
            return Integer.MAX_VALUE;
        }
        LocalDate period = periodStart(operation);
        int ipRemaining = remaining(SCOPE_IP, ipOf(user), operation.name(), period, demo.ipLimit(operation.name()));
        int globalRemaining = remaining(SCOPE_GLOBAL, GLOBAL_KEY, operation.name(), period, demo.globalLimit(operation.name()));
        return Math.min(ipRemaining, globalRemaining);
    }

    public String currentIp(User user) {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            HttpServletRequest request = servlet.getRequest();
            return normalizeIp(ClientAddress.of(request));
        }
        return ipOf(user);
    }

    @EventListener
    @Transactional
    public void onAccountDeleted(AccountDeletedEvent event) {
        ledger.deleteByUserId(event.userId());
    }

    private void consumeScope(String scope, String scopeKey, String operation, LocalDate period, int limit, String message) {
        if (limit <= 0 || used(scope, scopeKey, operation, period) >= limit) {
            throw tooMany(message, resetAt(operation));
        }
        increment(scope, scopeKey, operation, period);
        if (used(scope, scopeKey, operation, period) > limit) {
            throw tooMany(message, resetAt(operation));
        }
    }

    private void increment(String scope, String scopeKey, String operation, LocalDate period) {
        DemoQuotaCounter counter = lockedCounter(scope, scopeKey, operation, period);
        counter.increment();
        counters.save(counter);
    }

    private DemoQuotaCounter lockedCounter(String scope, String scopeKey, String operation, LocalDate period) {
        return counters.findForUpdateByScopeAndScopeKeyAndOperationAndPeriodStart(scope, scopeKey, operation, period)
                .orElseGet(() -> createCounter(scope, scopeKey, operation, period));
    }

    private DemoQuotaCounter createCounter(String scope, String scopeKey, String operation, LocalDate period) {
        try {
            return counters.saveAndFlush(new DemoQuotaCounter(scope, scopeKey, operation, period));
        } catch (DataIntegrityViolationException raced) {
            return counters.findForUpdateByScopeAndScopeKeyAndOperationAndPeriodStart(scope, scopeKey, operation, period)
                    .orElseThrow(() -> raced);
        }
    }

    private int remaining(String scope, String scopeKey, String operation, LocalDate period, int limit) {
        return Math.max(0, limit - used(scope, scopeKey, operation, period));
    }

    private int used(String scope, String scopeKey, String operation, LocalDate period) {
        return counters.findByScopeAndScopeKeyAndOperationAndPeriodStart(scope, scopeKey, operation, period)
                .map(DemoQuotaCounter::getUsed)
                .orElse(0);
    }

    private String ipOf(User user) {
        if (user != null && user.getDemoIp() != null && !user.getDemoIp().isBlank()) {
            return normalizeIp(user.getDemoIp());
        }
        return currentIp(user);
    }

    public static String normalizeIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return "unknown";
        }
        return ip.length() <= 64 ? ip : ip.substring(0, 64);
    }

    private static LocalDate periodStart(UsageOperation operation) {
        return operation == UsageOperation.CHAT_MESSAGE ? dayStart() : monthStart();
    }

    private static LocalDate periodStart(String operation) {
        return SESSION_OPERATION.equals(operation) || "CHAT_MESSAGE".equals(operation) ? dayStart() : monthStart();
    }

    private static Instant resetAt(UsageOperation operation) {
        return operation == UsageOperation.CHAT_MESSAGE ? nextDay() : nextMonth();
    }

    private static Instant resetAt(String operation) {
        return SESSION_OPERATION.equals(operation) || "CHAT_MESSAGE".equals(operation) ? nextDay() : nextMonth();
    }

    private static String limitMessage(UsageOperation operation) {
        return switch (operation) {
            case CHAT_MESSAGE -> "Daily Sapio AI message limit reached.";
            case WEB_SEARCH -> "Web search limit reached for this network.";
            case DOCUMENT_ANALYSIS -> "Document analysis limit reached for this network.";
            case DEEP_RESEARCH -> "Deep Research limit reached for this month.";
        };
    }

    private static LocalDate dayStart() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private static LocalDate monthStart() {
        return dayStart().with(TemporalAdjusters.firstDayOfMonth());
    }

    private static Instant nextDay() {
        return dayStart().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    private static Instant nextMonth() {
        return monthStart().plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    private static TooManyRequestsException tooMany(String message, Instant retryAt) {
        long seconds = Math.max(1, Duration.between(Instant.now(), retryAt).toSeconds());
        return new TooManyRequestsException(message, seconds);
    }
}
