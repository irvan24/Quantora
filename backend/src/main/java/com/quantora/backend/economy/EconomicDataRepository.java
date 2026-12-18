package com.quantora.backend.economy;

import com.quantora.backend.economy.EconomicSeries.Point;
import com.quantora.backend.economy.EconomicSeries.Use;
import java.sql.Array;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class EconomicDataRepository {
    private final JdbcTemplate db;

    EconomicDataRepository(JdbcTemplate db) {
        this.db = db;
    }

    List<EconomicSeries> series() {
        return db.query("""
                SELECT s.*, e.code, i.name, i.description, i.category, i.frequency, i.unit,
                       i.methodology, i.adjustment, ARRAY(
                           SELECT r.usage FROM economic_series_right r WHERE r.series_id = s.id
                           AND r.verified_on <= CURRENT_DATE AND
                           (r.decision = 'ALLOWED' OR
                            (r.decision = 'ALLOWED_WITH_CONDITIONS' AND r.conditions_confirmed))
                       ) AS permitted
                  FROM economic_series s
                  JOIN economic_entity e ON e.id = s.entity_id
                  JOIN economic_indicator i ON i.id = s.indicator_id
                 ORDER BY s.registry_version, i.id
                """, (rs, row) -> new EconomicSeries(rs.getString("id"), rs.getString("code"),
                rs.getString("indicator_id"), rs.getString("name"), rs.getString("description"),
                rs.getString("category"), rs.getString("frequency"), rs.getString("unit"),
                rs.getString("methodology"), rs.getString("adjustment"), rs.getString("provider"),
                rs.getString("dataset"), rs.getString("dataset_version"), rs.getString("provider_key"),
                rs.getString("original_producer"), rs.getBoolean("producer_verified"),
                rs.getString("source_url"), rs.getString("attribution"), rs.getInt("registry_version"),
                rs.getString("approved_feed_evidence") != null && !rs.getString("approved_feed_evidence").isBlank(),
                uses(rs.getArray("permitted")), arrayValues(rs.getArray("key_dimensions"))));
    }

    private static Set<Use> uses(Array array) throws SQLException {
        return arrayValues(array).stream().map(Use::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static List<String> arrayValues(Array array) throws SQLException {
        try {
            return List.of((String[]) array.getArray());
        } finally {
            array.free();
        }
    }

    List<Country> countries() {
        return db.query("SELECT code, name FROM economic_entity WHERE kind = 'COUNTRY' ORDER BY code",
                (rs, row) -> new Country(rs.getString("code"), rs.getString("name")));
    }

    boolean trySyncLock() {
        return Boolean.TRUE.equals(db.queryForObject("SELECT pg_try_advisory_xact_lock(54432022)", Boolean.class));
    }

    boolean coolingDown() {
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM economic_sync_run WHERE retry_not_before > now())
                """, Boolean.class));
    }

    record Country(String code, String name) {}
    record SyncState(Instant lastAttempt, Instant lastSuccess, String outcome) {}

    SyncState syncState(String id) {
        return db.queryForObject("""
                SELECT max(attempted_at) AS attempted,
                       max(completed_at) FILTER (WHERE outcome = 'SUCCESS') AS succeeded,
                       (SELECT outcome FROM economic_sync_run WHERE series_id = ?
                          ORDER BY attempted_at DESC, id DESC LIMIT 1) AS outcome
                  FROM economic_sync_run WHERE series_id = ?
                """, (rs, row) -> new SyncState(instant(rs.getTimestamp("attempted")),
                instant(rs.getTimestamp("succeeded")), rs.getString("outcome")), id, id);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    long start(String series, LocalDate from, LocalDate to, String url) {
        return db.queryForObject("""
                INSERT INTO economic_sync_run(series_id, requested_from, requested_to, request_url, outcome)
                VALUES (?, ?, ?, ?, 'RUNNING') RETURNING id
                """, Long.class, series, from, to, url);
    }

    void finish(long run, String failure, Instant retryNotBefore) {
        db.update("""
                UPDATE economic_sync_run SET completed_at = clock_timestamp(), outcome = ?,
                       failure_kind = ?, retry_not_before = ? WHERE id = ?
                """, failure == null ? "SUCCESS" : "FAILED", failure,
                retryNotBefore == null ? null : Timestamp.from(retryNotBefore), run);
    }

    record Changes(int inserted, int updated) {}

    Changes save(String series, long run, List<Point> points) {
        int inserted = 0;
        int updated = 0;
        for (var point : points) {
            var retrieved = Timestamp.from(point.retrievedAt());
            int created = db.update("""
                    INSERT INTO economic_observation(series_id, period_start, value, status, retrieved_at, published_on, run_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (series_id, period_start) DO NOTHING
                    """, series, point.period(), point.value(), point.status(), retrieved, point.publishedOn(), run);
            inserted += created;
            if (created != 0) continue;
            int changed = db.update("""
                    INSERT INTO economic_observation_revision
                    SELECT series_id, period_start, ?, value, status, retrieved_at, published_on, run_id
                    FROM economic_observation WHERE series_id = ? AND period_start = ?
                    AND (value IS DISTINCT FROM ? OR status IS DISTINCT FROM ? OR published_on IS DISTINCT FROM ?)
                    """, run, series, point.period(), point.value(), point.status(), point.publishedOn());
            if (changed > 0) {
                updated += db.update("""
                        UPDATE economic_observation SET value = ?, status = ?, retrieved_at = ?, published_on = ?, run_id = ?
                        WHERE series_id = ? AND period_start = ?
                        """, point.value(), point.status(), retrieved, point.publishedOn(), run, series, point.period());
            }
        }
        return new Changes(inserted, updated);
    }

    List<Point> points(String id, LocalDate from, LocalDate to, boolean latestOnly) {
        return db.query("""
                SELECT period_start, value, status, retrieved_at, published_on,
                       EXISTS (SELECT 1 FROM economic_observation_revision r
                                WHERE r.series_id = o.series_id AND r.period_start = o.period_start) AS locally_revised
                  FROM economic_observation o WHERE series_id = ? AND period_start BETWEEN ? AND ?
                 ORDER BY period_start DESC LIMIT ?
                """, (rs, row) -> new Point(rs.getObject("period_start", LocalDate.class),
                rs.getBigDecimal("value"), rs.getString("status"), rs.getTimestamp("retrieved_at").toInstant(),
                rs.getObject("published_on", LocalDate.class), rs.getBoolean("locally_revised")), id, from, to, latestOnly ? 1 : 240);
    }
}
