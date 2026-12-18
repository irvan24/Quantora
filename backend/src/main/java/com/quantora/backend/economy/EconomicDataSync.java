package com.quantora.backend.economy;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "sapio.economy.sync.enabled", havingValue = "true")
class EconomicDataSync {
    private static final Logger log = LoggerFactory.getLogger(EconomicDataSync.class);
    private final EconomicDataRepository repository;
    private final EconomicDataProvider provider;
    private final TransactionTemplate transactions;
    private final boolean allowInitial;
    private final boolean commercial;
    private final int historyYears;
    private final int revisionMonths;

    EconomicDataSync(EconomicDataRepository repository, EconomicDataProvider provider,
                     PlatformTransactionManager transactions,
                     @Value("${sapio.economy.sync.initial-import:false}") boolean allowInitial,
                     @Value("${sapio.economy.commercial:true}") boolean commercial,
                     @Value("${sapio.economy.sync.history-years:5}") int historyYears,
                     @Value("${sapio.economy.sync.revision-months:24}") int revisionMonths) {
        if (historyYears < 1 || historyYears > 20 || revisionMonths < 3 || revisionMonths > historyYears * 12) {
            throw new IllegalArgumentException("Invalid economic synchronization windows");
        }
        this.repository = repository;
        this.provider = provider;
        this.transactions = new TransactionTemplate(transactions);
        this.allowInitial = allowInitial;
        this.commercial = commercial;
        this.historyYears = historyYears;
        this.revisionMonths = revisionMonths;
    }

    @Scheduled(initialDelayString = "${sapio.economy.sync.initial-delay:PT10S}",
               fixedDelayString = "${sapio.economy.sync.interval:PT24H}")
    void synchronize() {
        for (var entry : repository.series()) {
            if (Thread.currentThread().isInterrupted()) return;
            try {
                transactions.executeWithoutResult(status -> check(entry.id()));
            } catch (RuntimeException ex) {
                log.warn("Economic synchronization transaction failed series={}", entry.id(), ex);
            }
        }
    }

    private void check(String id) {
        if (!repository.trySyncLock() || repository.coolingDown()) return;
        var series = repository.series().stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
        if (!series.canSync() || (commercial && !series.permitted().contains(EconomicSeries.Use.COMMERCIAL_USE))) {
            log.debug("Economic synchronization blocked by licensing or feed approval series={}", id);
            return;
        }
        var state = repository.syncState(id);
        var now = Instant.now();
        if (state.lastAttempt() != null && state.lastAttempt().isAfter(now.minus(Duration.ofHours(1)))) return;
        if (state.lastSuccess() == null && !allowInitial) return;
        var today = LocalDate.now(ZoneOffset.UTC);
        // Annual fiscal observations describe completed calendar years.
        var to = series.periodStart(series.monthsPerPeriod() == 12 ? today.minusYears(1) : today);
        int months = state.lastSuccess() == null ? historyYears * 12 : revisionMonths;
        var from = series.periodStart(to.minusMonths(months - series.monthsPerPeriod()));
        long run = repository.start(id, from, to, provider.request(series, from, to).toString());
        try {
            var points = provider.fetch(series, from, to);
            var changes = repository.save(id, run, points);
            repository.finish(run, null, null);
            long expected = java.time.temporal.ChronoUnit.MONTHS.between(from, to) / series.monthsPerPeriod() + 1;
            long missing = expected - points.stream().map(EconomicSeries.Point::value).filter(Objects::nonNull).count();
            log.info("Economic sync complete series={} run={} inserted={} updated={} missing={}",
                    id, run, changes.inserted(), changes.updated(), missing);
        } catch (EconomicDataProvider.Failure ex) {
            repository.finish(run, ex.kind, ex.retryNotBefore);
            log.warn("Economic sync failed series={} run={} reason={} retryNotBefore={}", id, run, ex.kind, ex.retryNotBefore);
        } catch (IOException ex) {
            repository.finish(run, "INVALID_RESPONSE", null);
            log.warn("Economic sync rejected invalid observations series={} run={} reason={}", id, run, ex.getMessage());
        } catch (InterruptedException ex) {
            repository.finish(run, "INTERRUPTED", null);
            Thread.currentThread().interrupt();
        }
    }
}
