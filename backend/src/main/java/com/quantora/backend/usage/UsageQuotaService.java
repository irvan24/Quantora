package com.quantora.backend.usage;

import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.config.UsageQuotaProperties;
import com.quantora.backend.user.entity.AccountPlan;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

@Service
public class UsageQuotaService {

    private final ActiveUsers users;
    private final UsageQuotaProperties properties;
    private final UsageCounterRepository counters;
    private final UsageLedgerRepository ledger;
    private final GenerationSlotRepository slots;
    private final ObjectMapper json;

    public UsageQuotaService(ActiveUsers users, UsageQuotaProperties properties, UsageCounterRepository counters,
                             UsageLedgerRepository ledger, GenerationSlotRepository slots, ObjectMapper json) {
        this.users = users;
        this.properties = properties;
        this.counters = counters;
        this.ledger = ledger;
        this.slots = slots;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public UsageSnapshot snapshot(Long userId) {
        User user = users.require(userId);
        AccountPlan plan = planOf(user);
        var limits = limits(plan);
        return new UsageSnapshot(
                plan.name(),
                meter(properties.concurrentGenerations(), slotUsed(userId), nextMinute()),
                meter(limits.chatMessagesPerDay(), used(userId, UsageOperation.CHAT_MESSAGE, dayStart()), nextDay()),
                meter(limits.webSearchesPerMonth(), used(userId, UsageOperation.WEB_SEARCH, monthStart()), nextMonth()),
                meter(limits.documentAnalysesPerMonth(), used(userId, UsageOperation.DOCUMENT_ANALYSIS, monthStart()), nextMonth()),
                meter(limits.deepResearchPerMonth(), used(userId, UsageOperation.DEEP_RESEARCH, monthStart()), nextMonth())
        );
    }

    public record PaidTools(boolean webSearch, boolean documents, int webRemaining, int documentRemaining) {
        static PaidTools allowed() {
            return new PaidTools(true, true, Integer.MAX_VALUE, Integer.MAX_VALUE);
        }
    }

    @Transactional(readOnly = true)
    public PaidTools paidTools(Long userId) {
        if (!properties.enabled()) {
            return PaidTools.allowed();
        }
        UsageSnapshot usage = snapshot(userId);
        int webRemaining = usage.webSearches().remaining();
        int documentRemaining = usage.documentAnalyses().remaining();
        return new PaidTools(webRemaining > 0, documentRemaining > 0, webRemaining, documentRemaining);
    }

    @Transactional
    public void consumeChat(Long userId, String clientMessageId) {
        consume(userId, UsageOperation.CHAT_MESSAGE, clientMessageId, dayStart(), limits(planOf(users.requireForUpdate(userId))).chatMessagesPerDay(),
                "Daily Sapio AI message limit reached.");
    }

    @Transactional
    public void consumeResearch(Long userId, String clientMessageId) {
        consume(userId, UsageOperation.DEEP_RESEARCH, clientMessageId, monthStart(),
                limits(planOf(users.requireForUpdate(userId))).deepResearchPerMonth(),
                "Deep Research limit reached for this month.");
    }

    @Transactional
    public void recordChatTools(Long userId, String submissionId, String toolEvents) {
        users.requireForUpdate(userId);
        if (toolEvents == null || toolEvents.isBlank()) {
            return;
        }
        JsonNode events = json.readTree(toolEvents);
        if (!events.isArray()) {
            return;
        }
        int searches = 0;
        int documents = 0;
        for (JsonNode event : events) {
            String name = event.path("name").asString("");
            if ("web_search".equals(name) || "web_extract".equals(name)) {
                searches++;
            } else if ("search_documents".equals(name) || "inspect_filing".equals(name)) {
                documents++;
            }
        }
        recordPaidTools(userId, submissionId, searches, documents);
    }

    @Transactional
    public void recordPaidTools(Long userId, String keyPrefix, int searches, int documents) {
        users.requireForUpdate(userId);
        var limits = limits(planOf(users.require(userId)));
        for (int i = 0; i < searches; i++) {
            recordOrSkip(userId, UsageOperation.WEB_SEARCH, keyPrefix + ":web:" + i, monthStart(), limits.webSearchesPerMonth());
        }
        for (int i = 0; i < documents; i++) {
            recordOrSkip(userId, UsageOperation.DOCUMENT_ANALYSIS, keyPrefix + ":doc:" + i, monthStart(),
                    limits.documentAnalysesPerMonth());
        }
    }

    @Transactional
    public void acquireSlot(Long userId, String holder, Instant leaseUntil) {
        if (!properties.enabled()) {
            return;
        }
        users.requireForUpdate(userId);
        Instant now = Instant.now();
        GenerationSlot slot = slots.findById(userId).orElse(null);
        if (slot != null && slot.getLeaseUntil().isAfter(now) && !holder.equals(slot.getHolder())) {
            throw tooMany("A response is already being generated.", slot.getLeaseUntil());
        }
        if (slot == null) {
            slots.save(new GenerationSlot(userId, holder, leaseUntil));
        } else {
            slot.occupy(holder, leaseUntil);
        }
    }

    @Transactional
    public void releaseSlot(Long userId, String holder) {
        slots.findById(userId).ifPresent(slot -> {
            if (holder.equals(slot.getHolder())) {
                slots.delete(slot);
            }
        });
    }

    @EventListener
    @Transactional
    public void onAccountDeleted(AccountDeletedEvent event) {
        ledger.deleteByUserId(event.userId());
        counters.deleteByUserId(event.userId());
        slots.deleteById(event.userId());
    }

    public int researchLimit(User user) {
        return limits(planOf(user)).deepResearchPerMonth();
    }

    private void consume(Long userId, UsageOperation operation, String key, LocalDate period, int limit, String message) {
        if (!properties.enabled()) {
            return;
        }
        if (ledger.existsByUserIdAndOperationAndIdempotencyKey(userId, operation.name(), key)) {
            return;
        }
        if (limit <= 0 || used(userId, operation, period) >= limit) {
            throw tooMany(message, resetAt(operation));
        }
        try {
            ledger.saveAndFlush(new UsageLedgerEntry(userId, operation, key, period, Instant.now()));
        } catch (DataIntegrityViolationException duplicate) {
            return;
        }
        UsageCounter counter = counters.findByUserIdAndOperationAndPeriodStart(userId, operation.name(), period)
                .orElseGet(() -> new UsageCounter(userId, operation, period));
        counter.increment();
        counters.save(counter);
    }

    private void recordOrSkip(Long userId, UsageOperation operation, String key, LocalDate period, int limit) {
        if (!properties.enabled() || ledger.existsByUserIdAndOperationAndIdempotencyKey(userId, operation.name(), key)) {
            return;
        }
        if (limit <= 0 || used(userId, operation, period) >= limit) {
            return;
        }
        try {
            ledger.saveAndFlush(new UsageLedgerEntry(userId, operation, key, period, Instant.now()));
        } catch (DataIntegrityViolationException duplicate) {
            return;
        }
        UsageCounter counter = counters.findByUserIdAndOperationAndPeriodStart(userId, operation.name(), period)
                .orElseGet(() -> new UsageCounter(userId, operation, period));
        counter.increment();
        counters.save(counter);
    }

    private int used(Long userId, UsageOperation operation, LocalDate period) {
        return counters.findByUserIdAndOperationAndPeriodStart(userId, operation.name(), period)
                .map(UsageCounter::getUsed).orElse(0);
    }

    private int slotUsed(Long userId) {
        return slots.findById(userId).filter(slot -> slot.getLeaseUntil().isAfter(Instant.now())).isPresent() ? 1 : 0;
    }

    private UsageQuotaProperties.PlanLimits limits(AccountPlan plan) {
        return plan == AccountPlan.PRO ? properties.pro() : properties.free();
    }

    private static AccountPlan planOf(User user) {
        return user.getPlan() == null ? AccountPlan.FREE : user.getPlan();
    }

    private static UsageSnapshot.Meter meter(int limit, int used, Instant resetsAt) {
        int safeUsed = Math.max(0, used);
        return new UsageSnapshot.Meter(limit, safeUsed, Math.max(0, limit - safeUsed), resetsAt);
    }

    private Instant resetAt(UsageOperation operation) {
        return operation == UsageOperation.CHAT_MESSAGE ? nextDay() : nextMonth();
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

    private static Instant nextMinute() {
        return Instant.now().plus(Duration.ofMinutes(1));
    }

    private static TooManyRequestsException tooMany(String message, Instant retryAt) {
        long seconds = Math.max(1, Duration.between(Instant.now(), retryAt).toSeconds());
        return new TooManyRequestsException(message, seconds);
    }
}
