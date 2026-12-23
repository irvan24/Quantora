package com.quantora.backend.marketdata.sec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "sapio.sec.catalog.refresh-enabled", havingValue = "true")
class SecCatalogRefresh {
    private static final Logger log = LoggerFactory.getLogger(SecCatalogRefresh.class);
    private static final int MIN_LISTINGS = 1_000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final SecEdgarClient edgar;

    SecCatalogRefresh(JdbcTemplate jdbc, PlatformTransactionManager transactions, SecEdgarClient edgar) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.edgar = edgar;
        edgar.requireContact();
    }

    @Scheduled(initialDelayString = "PT3S", fixedDelayString = "PT1H")
    void refresh() {
        try {
            transaction.executeWithoutResult(status -> {
                // One upstream attempt per hour across replicas sharing this database.
                if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(54432021)", Boolean.class))) return;
                if (jdbc.update("""
                        UPDATE sec_catalog_refresh_control SET attempted_at = now()
                        WHERE singleton AND (attempted_at IS NULL OR attempted_at <= now() - interval '1 hour')
                          AND NOT EXISTS (SELECT 1 FROM sec_catalog_snapshot
                                          WHERE refreshed_at > now() - interval '24 hours')
                        """) == 0) return;
                Snapshot snapshot;
                try {
                    snapshot = parse(edgar.catalog());
                    var previous = jdbc.query("SELECT listing_count FROM sec_catalog_snapshot",
                            (rs, row) -> rs.getInt(1));
                    if (!previous.isEmpty() && snapshot.listings().size() * 2 < previous.getFirst()) {
                        throw new IOException("SEC catalog shrank by more than half.");
                    }
                } catch (IOException | RuntimeException ex) {
                    log.warn("SEC company catalog download or validation failed. Retaining last snapshot.", ex);
                    return;
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return;
                }
                replace(snapshot);
                log.info("Loaded {} SEC company listings", snapshot.listings().size());
            });
        } catch (RuntimeException ex) {
            log.warn("SEC company catalog transaction failed. Retaining last snapshot.", ex);
        }
    }

    static Snapshot parse(JsonNode root) throws IOException {
        var fields = root.path("fields");
        var data = root.path("data");
        if (!fields.isArray() || !data.isArray()) throw new IOException("Unexpected SEC catalog structure.");
        var columns = new ArrayList<String>();
        fields.forEach(node -> columns.add(node.asString()));
        if (!columns.containsAll(List.of("cik", "name", "ticker", "exchange"))) {
            throw new IOException("Missing SEC catalog columns.");
        }
        int cikColumn = columns.indexOf("cik");
        int nameColumn = columns.indexOf("name");
        int tickerColumn = columns.indexOf("ticker");
        int exchangeColumn = columns.indexOf("exchange");
        var names = new LinkedHashMap<Long, String>();
        var listings = new LinkedHashSet<Row>();
        for (var entry : data) {
            if (!entry.isArray() || entry.size() != columns.size()) throw new IOException("Malformed SEC catalog row.");
            var identifier = entry.get(cikColumn);
            long cik = identifier.isIntegralNumber() ? identifier.asLong() : 0;
            String name = requiredText(entry.get(nameColumn));
            String ticker = requiredText(entry.get(tickerColumn)).toUpperCase(Locale.ROOT);
            var exchangeValue = entry.get(exchangeColumn);
            if (!exchangeValue.isNull() && !exchangeValue.isTextual()) throw new IOException("Malformed SEC exchange.");
            String exchange = exchangeValue.isNull() ? "" : exchangeValue.asString().trim().toUpperCase(Locale.ROOT);
            if (cik < 1 || cik > 9999999999L || ticker.length() > 40 || exchange.length() > 80 || name.length() > 500) {
                throw new IOException("Malformed SEC issuer or listing.");
            }
            names.putIfAbsent(cik, name);
            listings.add(new Row(cik, ticker, exchange));
        }
        if (listings.size() < MIN_LISTINGS) throw new IOException("SEC catalog is unexpectedly small.");
        return new Snapshot(names, List.copyOf(listings));
    }

    private static String requiredText(JsonNode field) throws IOException {
        if (!field.isTextual() || field.asString().isBlank()) throw new IOException("Missing SEC catalog value.");
        return field.asString().trim();
    }

    private void replace(Snapshot snapshot) {
        jdbc.update("DELETE FROM sec_catalog_listing");
        jdbc.update("DELETE FROM sec_catalog_issuer");
        jdbc.batchUpdate("INSERT INTO sec_catalog_issuer (cik, name) VALUES (?, ?)",
                snapshot.names().entrySet().stream().map(entry -> new Object[]{entry.getKey(), entry.getValue()}).toList());
        jdbc.batchUpdate("INSERT INTO sec_catalog_listing (cik, ticker, exchange) VALUES (?, ?, ?)",
                snapshot.listings().stream().map(row -> new Object[]{row.cik(), row.ticker(), row.exchange()}).toList());
        jdbc.update("""
                INSERT INTO sec_catalog_snapshot (singleton, refreshed_at, listing_count) VALUES (true, now(), ?)
                ON CONFLICT (singleton) DO UPDATE SET refreshed_at = excluded.refreshed_at,
                    listing_count = excluded.listing_count
                """, snapshot.listings().size());
    }

    record Row(long cik, String ticker, String exchange) {}
    record Snapshot(Map<Long, String> names, List<Row> listings) {}
}
