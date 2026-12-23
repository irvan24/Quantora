package com.quantora.backend.marketdata.sec;

import com.quantora.backend.common.exception.ServiceUnavailableException;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Repository
public class SecCompanyReferenceProvider implements CompanyReferenceProvider {
    private static final String FROM = """
            FROM sec_catalog_listing l JOIN sec_catalog_issuer i ON i.cik = l.cik
            """;
    private static final String SELECT = """
            SELECT l.cik, l.ticker, l.exchange, i.name,
                   (SELECT count(*) FROM sec_catalog_listing a WHERE a.ticker = l.ticker) = 1 AS unique_ticker
            """ + FROM;
    private static final String FILTER = """
            WHERE (:exchange = '' OR l.exchange = :exchange)
              AND (:query = '' OR lower(l.ticker) LIKE :contains OR lower(i.name) LIKE :contains)
            """;
    private static final String ORDER = """
            ORDER BY CASE WHEN lower(l.ticker) = :query THEN 0
                          WHEN lower(i.name) = :query THEN 1
                          WHEN lower(l.ticker) LIKE :prefix THEN 2
                          WHEN lower(i.name) LIKE :name_prefix THEN 3 ELSE 4 END,
                     CASE WHEN :query <> '' AND lower(i.name) LIKE :name_prefix THEN char_length(i.name) END,
                     lower(i.name), l.ticker, l.exchange, l.cik
            """;

    private final JdbcClient jdbc;

    public SecCompanyReferenceProvider(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Listing> search(String query, int limit) {
        return discover(query, "", 0, limit).items();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page discover(String query, String exchange, int page, int size) {
        var refreshedAt = requireSnapshot();
        var term = query.toLowerCase(Locale.ROOT);
        long total = base("SELECT count(*) " + FROM + FILTER, term, exchange)
                .query(Long.class).single();
        var rows = base(SELECT + FILTER + ORDER + " LIMIT :limit OFFSET :offset", term, exchange)
                .param("prefix", term + "%").param("name_prefix", term + " %").param("limit", size).param("offset", (long) page * size);
        var exchanges = jdbc.sql("""
                SELECT DISTINCT exchange FROM sec_catalog_listing WHERE exchange <> '' ORDER BY exchange
                """).query(String.class).list();
        return new Page(listings(rows), page, size, total, exchanges, refreshedAt);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Listing> lookup(List<String> symbols) {
        if (symbols.isEmpty()) return List.of();
        requireSnapshot();
        return listings(jdbc.sql(SELECT + " WHERE l.ticker IN (:symbols) ORDER BY l.ticker, l.exchange, l.cik")
                .param("symbols", symbols));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ExactMatches resolve(String symbol) {
        return new ExactMatches(lookup(List.of(symbol)), requireSnapshot());
    }

    private Instant requireSnapshot() {
        return jdbc.sql("SELECT refreshed_at FROM sec_catalog_snapshot WHERE singleton")
                .query(Timestamp.class).optional().map(Timestamp::toInstant)
                .orElseThrow(() -> new ServiceUnavailableException("Company catalog has not been imported yet."));
    }

    private JdbcClient.StatementSpec base(String sql, String query, String exchange) {
        return jdbc.sql(sql).param("query", query).param("exchange", exchange)
                .param("contains", "%" + query + "%");
    }

    private List<Listing> listings(JdbcClient.StatementSpec statement) {
        return statement.query((rs, row) -> {
            String cik = String.format(Locale.ROOT, "%010d", rs.getLong("cik"));
            String ticker = rs.getString("ticker");
            String exchange = rs.getString("exchange");
            return new Listing(cik + ":" + ticker + ":" + exchange, cik, ticker, rs.getString("name"),
                    exchange.isEmpty() ? null : exchange,
                    rs.getBoolean("unique_ticker") && InstrumentSymbols.isValid(ticker));
        }).list();
    }
}
