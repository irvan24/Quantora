package com.quantora.backend.marketdata.sec;

import com.quantora.backend.common.exception.ServiceUnavailableException;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider.Listing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class SecBusinessService {
    private static final Logger log = LoggerFactory.getLogger(SecBusinessService.class);
    private static final int LOCK_NAMESPACE = 18260401;
    private static final Duration ERROR_RETRY = Duration.ofMinutes(5);

    private final SecCompanyReferenceProvider catalog;
    private final SecEdgarClient edgar;
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final Duration freshness;
    private final boolean contentReuse;
    private final Set<String> linkOnlyCiks;

    SecBusinessService(SecCompanyReferenceProvider catalog, SecEdgarClient edgar, JdbcClient jdbc,
                       ObjectMapper json, PlatformTransactionManager transactions,
                       @Value("${sapio.sec.business.freshness-hours:24}") long freshnessHours,
                       @Value("${sapio.sec.business.content-reuse:true}") boolean contentReuse,
                       @Value("${sapio.sec.business.link-only-ciks:}") String linkOnlyCiks) {
        if (freshnessHours < 1) throw new IllegalArgumentException("SEC Business freshness must be positive.");
        this.catalog = catalog;
        this.edgar = edgar;
        this.jdbc = jdbc;
        this.json = json;
        this.transaction = new TransactionTemplate(transactions);
        this.freshness = Duration.ofHours(freshnessHours);
        this.contentReuse = contentReuse;
        this.linkOnlyCiks = Arrays.stream(linkOnlyCiks.split(",")).map(String::strip)
                .filter(s -> !s.isEmpty()).map(s -> {
                    if (!s.matches("[0-9]{10}")) throw new IllegalArgumentException("Link-only CIKs must have ten digits.");
                    return s;
                }).collect(Collectors.toUnmodifiableSet());
    }

    enum Status { AVAILABLE, PARTIAL, NO_SEC_LISTING, NO_FILING, LINK_ONLY, UNAVAILABLE, ERROR }

    record Filing(String cik, String accession, LocalDate reportingPeriod, LocalDate filedOn, String sourceUrl) {}
    record Workspace(Status status, Filing filing, Instant retrievedAt, boolean stale, List<SecBusinessExtractor.Section> sections) {
        static Workspace empty(Status status) {
            return new Workspace(status, null, null, false, List.of());
        }
    }

    private record Cached(Workspace data, Instant nextCheck, boolean lastCheckFailed) {
        Workspace view(boolean reuse) {
            if (!reuse && data.filing() != null) {
                return new Workspace(Status.LINK_ONLY, data.filing(), data.retrievedAt(), lastCheckFailed, List.of());
            }
            return new Workspace(data.status(), data.filing(), data.retrievedAt(), lastCheckFailed && data.filing() != null, data.sections());
        }
    }

    public record Extract(String status, Filing filing, Instant retrievedAt, boolean stale, List<String> excerpts) {}

    public Extract forAssistant(String symbol) {
        var data = get(symbol);
        var excerpts = data.sections().stream().limit(4).map(section -> section.id() + " " +
                section.blocks().stream().map(SecBusinessExtractor.Block::text)
                        .filter(t -> t != null && !t.isBlank()).limit(3).collect(Collectors.joining(" ")))
                .map(t -> t.substring(0, Math.min(350, t.length()))).toList();
        return new Extract(data.status().name(), data.filing(), data.retrievedAt(), data.stale(), excerpts);
    }

    boolean canReuse(String cik) {
        return contentReuse && !linkOnlyCiks.contains(cik);
    }

    Workspace get(String symbol) {
        List<String> ciks;
        try {
            ciks = catalog.resolve(symbol).items().stream().map(Listing::cik).distinct().toList();
        } catch (ServiceUnavailableException ex) {
            return Workspace.empty(Status.ERROR);
        }
        if (ciks.size() != 1) return Workspace.empty(Status.NO_SEC_LISTING);
        String cik = ciks.getFirst();
        boolean reuse = canReuse(cik);
        var saved = cached(cik);
        if (fresh(saved, reuse)) return saved.view(reuse);
        // Keep the lock and the cache write in one transaction. Other instances re-read before fetching.
        return transaction.execute(ignored -> {
            jdbc.sql("SELECT pg_advisory_xact_lock(:lock)")
                    .param("lock", LOCK_NAMESPACE * 10_000_000_000L + Long.parseLong(cik))
                    .query((rs, row) -> Boolean.TRUE).single();
            var current = cached(cik);
            if (!reuse && current != null && !current.data().sections().isEmpty()) {
                var old = current.data();
                return save(cik, new Workspace(Status.LINK_ONLY, old.filing(), old.retrievedAt(), false, List.of()), false, freshness);
            }
            return fresh(current, reuse) ? current.view(reuse) : refresh(cik, current, reuse);
        });
    }

    private boolean fresh(Cached entry, boolean reuse) {
        return entry != null && Instant.now().isBefore(entry.nextCheck())
                && (reuse ? entry.data().status() != Status.LINK_ONLY || entry.lastCheckFailed()
                          : entry.data().sections().isEmpty());
    }

    private Workspace refresh(String cik, Cached current, boolean reuse) {
        Filing filing = null;
        try {
            Document document = latest(cik);
            Instant now = Instant.now();
            if (document == null) {
                if (current != null && current.data().filing() != null) {
                    throw new IOException("Previously available SEC filing missing from the submissions feed.");
                }
                return save(cik, new Workspace(Status.NO_FILING, null, now, false, List.of()), false, freshness);
            }
            filing = document.filing();
            var previous = current == null ? null : current.data();
            if (!reuse) {
                // A rights change takes effect on reads and removes previously cached content on refresh.
                return save(cik, new Workspace(Status.LINK_ONLY, filing, now, false, List.of()), false, freshness);
            }
            if (previous != null && !previous.sections().isEmpty()
                    && (previous.filing().accession().equals(filing.accession())
                    || previous.filing().filedOn().isAfter(filing.filedOn()))) {
                return save(cik, previous, false, freshness);
            }

            var sections = SecBusinessExtractor.extract(edgar.filing(cik, filing.accession(), document.name()));
            if (sections.isEmpty() && previous != null && !previous.sections().isEmpty()) {
                throw new IOException("New SEC filing has no reliably identified sections.");
            }
            var status = sections.size() == 4 ? Status.AVAILABLE : sections.isEmpty() ? Status.UNAVAILABLE : Status.PARTIAL;
            return save(cik, new Workspace(status, filing, Instant.now(), false, sections), false, freshness);
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("SEC Business refresh failed for CIK {}: {}", cik, ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return current == null ? Workspace.empty(Status.ERROR) : new Cached(current.data(), current.nextCheck(), true).view(reuse);
        }
        Workspace fallback = current != null && current.data().filing() != null ? current.data()
                : new Workspace(Status.ERROR, filing, null, false, List.of());
        if (!reuse && fallback.filing() != null) {
            fallback = new Workspace(Status.LINK_ONLY, fallback.filing(), fallback.retrievedAt(), false, List.of());
        }
        return save(cik, fallback, true, ERROR_RETRY);
    }

    private Cached cached(String cik) {
        return jdbc.sql("SELECT payload, next_check_at, last_check_failed FROM sec_business_filing WHERE cik = :cik")
                .param("cik", Long.parseLong(cik))
                .query((rs, row) -> new Cached(json.readValue(rs.getString("payload"), Workspace.class),
                        rs.getTimestamp("next_check_at").toInstant(), rs.getBoolean("last_check_failed")))
                .optional().orElse(null);
    }

    private Workspace save(String cik, Workspace result, boolean failed, Duration recheck) {
        Instant next = Instant.now().plus(recheck);
        jdbc.sql("""
                INSERT INTO sec_business_filing (cik, payload, next_check_at, last_check_failed)
                VALUES (:cik, CAST(:payload AS jsonb), :next, :failed)
                ON CONFLICT (cik) DO UPDATE SET payload = EXCLUDED.payload,
                    next_check_at = EXCLUDED.next_check_at, last_check_failed = EXCLUDED.last_check_failed
                """).param("cik", Long.parseLong(cik)).param("payload", json.writeValueAsString(result))
                .param("next", Timestamp.from(next)).param("failed", failed).update();
        return new Cached(result, next, failed).view(true);
    }

    private record Document(Filing filing, String name) {}

    private Document latest(String cik) throws IOException, InterruptedException {
        var filings = edgar.submissions(cik).path("filings");
        Document latest = annual(cik, filings.path("recent"));
        if (latest != null) return latest;
        // The SEC orders historical files newest first. Stop once a 10-K is found.
        for (var archive : filings.path("files")) {
            String name = archive.path("name").asString();
            if (!name.startsWith("CIK" + cik + "-submissions-")) throw new IOException("Unexpected SEC submissions archive.");
            latest = annual(cik, edgar.olderSubmissions(name));
            if (latest != null) return latest;
        }
        return null;
    }

    private static Document annual(String cik, JsonNode history) throws IOException {
        var forms = history.path("form");
        if (!forms.isArray()) throw new IOException("Missing SEC submission forms.");
        for (int i = 0; i < forms.size(); i++) {
            if (!"10-K".equals(forms.path(i).asString())) continue;
            try {
                String accession = history.path("accessionNumber").path(i).asString();
                String name = history.path("primaryDocument").path(i).asString();
                String reportDate = history.path("reportDate").path(i).asString();
                var filing = new Filing(cik, accession, reportDate.isBlank() ? null : LocalDate.parse(reportDate),
                        LocalDate.parse(history.path("filingDate").path(i).asString()), SecEdgarClient.filingUrl(cik, accession, name));
                return new Document(filing, name);
            } catch (IllegalArgumentException | java.time.DateTimeException ex) {
                throw new IOException("Invalid SEC 10-K metadata.", ex);
            }
        }
        return null;
    }
}
