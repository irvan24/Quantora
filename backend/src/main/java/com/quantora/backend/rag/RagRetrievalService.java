package com.quantora.backend.rag;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.NotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

@Service
public class RagRetrievalService {
    private static final int DIMENSIONS = 1024;
    private static final Map<String, Integer> FILTERS = Map.ofEntries(
            Map.entry("source_id", 63), Map.entry("document_id", 64), Map.entry("format", 16),
            Map.entry("subject", 160), Map.entry("module", 160), Map.entry("lesson", 160),
            Map.entry("kind", 16), Map.entry("company", 400), Map.entry("ticker", 32),
            Map.entry("filing_form", 16), Map.entry("fiscal_year", 4));
    private static final int RRF_CONSTANT = 60;
    private static final int FUSION_DEPTH = 64;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final int defaultTopK;
    private final int maxTopK;

    public RagRetrievalService(JdbcTemplate jdbc, ObjectMapper json,
                               @Value("${rag.retrieval.default-top-k:8}") int defaultTopK,
                               @Value("${rag.retrieval.max-top-k:32}") int maxTopK) {
        if (defaultTopK < 1 || maxTopK < defaultTopK || maxTopK > 100) {
            throw new IllegalArgumentException("Invalid RAG retrieval top-K configuration");
        }
        this.jdbc = jdbc;
        this.json = json;
        this.defaultTopK = defaultTopK;
        this.maxTopK = maxTopK;
    }

    public record Provenance(String documentId, String documentVersion, String sourceId,
                             int chunkIndex, JsonNode document, JsonNode chunk) {}
    public record Hit(String chunkId, String content, double distance, double similarity, Provenance provenance,
                      @JsonInclude(JsonInclude.Include.NON_NULL) Double rrfScore) {}

    public List<Hit> search(JsonNode body) {
        Long requester = requester(body);
        var identity = identity(body);
        String vector = queryVector(body.path("vector"));
        int topK = body.path("top_k").isMissingNode() ? defaultTopK : positiveInt(body.path("top_k"));
        require(topK <= maxTopK);
        JsonNode filters = body.path("filters");
        require(filters.isMissingNode() || filters.isObject());
        for (String field : filters.propertyNames()) {
            require(FILTERS.containsKey(field));
            field(filters, field, FILTERS.get(field));
        }

        String mode = body.path("mode").isMissingNode() ? "semantic" : field(body, "mode", 16);
        require("semantic".equals(mode) || "hybrid".equals(mode));
        boolean hybrid = "hybrid".equals(mode);
        var parameters = new ArrayList<>();
        parameters.add(requester);
        parameters.add(filters.isMissingNode() ? "{}" : filters.toString());
        parameters.addAll(identity);
        parameters.add(vector);
        if (hybrid) {
            parameters.add(field(body, "query", 2048));
            int depth = Math.max(FUSION_DEPTH, topK);
            parameters.add(depth);
            parameters.add(depth);
            parameters.add(RRF_CONSTANT);
            parameters.add(RRF_CONSTANT);
        }
        parameters.add(topK);

        // Both ranking branches use the same materialized eligibility checks.
        return jdbc.query(ELIGIBLE_RANKS + (hybrid ? HYBRID_RANKS : SEMANTIC_RANKS), (rs, row) -> {
            double distance = rs.getDouble("distance");
            return new Hit(rs.getString("chunk_id"), rs.getString("content"), distance, 1 - distance,
                    new Provenance(rs.getString("document_id"), rs.getString("document_version"),
                            rs.getString("source_id"), rs.getInt("chunk_index"),
                            json.readTree(rs.getString("document_metadata")),
                            json.readTree(rs.getString("chunk_metadata"))),
                    hybrid ? rs.getDouble("rrf_score") : null);
        }, parameters.toArray());
    }

    private static final String VISIBLE_DOCUMENT = """
            ((d.owner_id = r.requester AND EXISTS (
                SELECT 1 FROM users u WHERE u.id = r.requester AND u.deleted_at IS NULL
            )) OR (d.owner_id IS NULL AND r.requester IS NOT NULL AND d.source_id = 'sapios-learn'
                AND d.metadata -> 'origin' ->> 'format' = 'learn'
                AND d.metadata -> 'learn' @> '{"publication_status":"published",
                    "approval_status":"approved","fixture":false}'::jsonb)
            OR (d.owner_id IS NULL AND d.source_id = 'sec-edgar'
                AND d.metadata -> 'origin' ->> 'format' = 'html'))
            """;

    public List<String> visiblePassages(Long owner, JsonNode passages) {
        require(passages.isArray() && !passages.isEmpty() && passages.size() <= 24);
        for (JsonNode passage : passages) {
            require(passage.isObject() && passage.size() == 3);
            for (String field : List.of("document_id", "document_version", "chunk_id")) {
                require(passage.path(field).isString() && passage.path(field).asString().matches("[0-9a-f]{64}"));
            }
        }
        return jdbc.queryForList("""
                SELECT DISTINCT c.chunk_id
                FROM jsonb_to_recordset(CAST(? AS jsonb)) AS p(document_id text, document_version text, chunk_id text)
                JOIN rag_documents d ON d.document_id=p.document_id AND d.document_version=p.document_version
                JOIN rag_document_chunks c ON c.document_id=d.id AND c.chunk_id=p.chunk_id
                CROSS JOIN (SELECT CAST(? AS bigint) AS requester) r
                WHERE d.active AND c.chunk_index < d.expected_chunk_count AND %s
                """.formatted(VISIBLE_DOCUMENT), String.class, passages.toString(), owner);
    }

    private static final String ELIGIBLE_RANKS = """
                WITH request AS (
                    SELECT CAST(? AS bigint) AS requester, CAST(? AS jsonb) AS filters
                ), compatible AS (
                    SELECT d.id, c.id AS chunk_key, d.document_id, d.document_version, d.source_id,
                           d.metadata AS document_metadata, c.chunk_id, c.chunk_index, c.content,
                           c.metadata AS chunk_metadata, e.embedding,
                           count(*) OVER (PARTITION BY d.id) = d.expected_chunk_count AS complete
                    FROM rag_documents d
                    JOIN rag_document_chunks c ON c.document_id = d.id
                    JOIN rag_chunk_embeddings e ON e.chunk_id = c.id
                    CROSS JOIN request r
                    WHERE d.active AND c.chunk_index < d.expected_chunk_count
                      AND %s
                      AND e.provider = ? AND e.model = ? AND e.model_revision = ?
                      AND e.preprocessing_version = ?
                      AND coalesce(r.filters ->> 'source_id', d.source_id) = d.source_id
                      AND coalesce(r.filters ->> 'document_id', d.document_id) = d.document_id
                      AND (r.filters ->> 'format' IS NULL OR
                          r.filters ->> 'format' = d.metadata -> 'origin' ->> 'format')
                      AND (r.filters ->> 'company' IS NULL OR
                          lower(r.filters ->> 'company') = lower(d.metadata -> 'origin' ->> 'company'))
                      AND (r.filters ->> 'ticker' IS NULL OR
                          lower(r.filters ->> 'ticker') = lower(d.metadata -> 'origin' ->> 'ticker'))
                      AND (r.filters ->> 'filing_form' IS NULL OR
                          r.filters ->> 'filing_form' = d.metadata -> 'origin' ->> 'filing_form')
                      AND (r.filters ->> 'fiscal_year' IS NULL OR
                          r.filters ->> 'fiscal_year' = d.metadata -> 'origin' ->> 'fiscal_year')
                      AND (r.filters ->> 'subject' IS NULL OR
                          r.filters ->> 'subject' = d.metadata -> 'learn' ->> 'subject')
                      AND (r.filters ->> 'module' IS NULL OR
                          r.filters ->> 'module' = d.metadata -> 'learn' ->> 'module')
                      AND (r.filters ->> 'lesson' IS NULL OR
                          r.filters ->> 'lesson' = d.metadata -> 'learn' ->> 'lesson')
                ), eligible AS MATERIALIZED (
                    SELECT c.* FROM compatible c CROSS JOIN request r
                    WHERE complete AND vector_norm(embedding) > 0
                      AND (r.filters ->> 'kind' IS NULL OR r.filters ->> 'kind' = c.chunk_metadata ->> 'kind')
                ), ranked AS (
                    SELECT *, embedding <=> CAST(? AS vector(1024)) AS distance FROM eligible
                )
                """.formatted(VISIBLE_DOCUMENT);

    private static final String SEMANTIC_RANKS = """
                SELECT * FROM ranked WHERE distance BETWEEN 0 AND 2
                ORDER BY distance, document_id, document_version, chunk_index, id LIMIT ?
                """;

    // Match any normalized lexeme so a question containing two issuers can find passages
    // about either issuer. Terms are quoted by PostgreSQL before being cast to tsquery.
    private static final String HYBRID_RANKS = """
                , lexical_query AS (
                    SELECT string_agg(quote_literal(term), ' | ')::tsquery AS terms
                    FROM unnest(tsvector_to_array(to_tsvector('english', ?))) AS lexemes(term)
                ), semantic AS (
                    SELECT chunk_key, row_number() OVER (
                        ORDER BY distance, document_id, document_version, chunk_index, id
                    ) AS rank
                    FROM ranked WHERE distance BETWEEN 0 AND 2
                    ORDER BY rank LIMIT ?
                ), lexical_scores AS (
                    SELECT r.chunk_key, r.document_id, r.document_version, r.chunk_index, r.id,
                           ts_rank(c.search_vector, q.terms, 1) AS score
                    FROM lexical_query q
                    JOIN rag_document_chunks c ON c.search_vector @@ q.terms
                    JOIN ranked r ON r.chunk_key = c.id
                    WHERE r.distance BETWEEN 0 AND 2
                ), lexical AS (
                    SELECT chunk_key, row_number() OVER (
                        ORDER BY score DESC, document_id, document_version, chunk_index, id
                    ) AS rank
                    FROM lexical_scores ORDER BY rank LIMIT ?
                ), fusion AS (
                    SELECT chunk_key, sum(contribution)::double precision AS rrf_score
                    FROM (
                        SELECT chunk_key, 1.0 / (? + rank) AS contribution FROM semantic
                        UNION ALL
                        SELECT chunk_key, 1.0 / (? + rank) AS contribution FROM lexical
                    ) contributions GROUP BY chunk_key
                )
                SELECT r.*, f.rrf_score FROM fusion f JOIN ranked r USING (chunk_key)
                ORDER BY f.rrf_score DESC, r.distance, r.document_id, r.document_version, r.chunk_index, r.id
                LIMIT ?
                """;

    @Transactional
    public void activate(JsonNode body) {
        Long owner = requester(body);
        String documentId = digest(body, "document_id");
        String version = digest(body, "document_version");
        int count = positiveInt(body.path("expected_chunk_count"));
        var identity = identity(body);

        // Serialize switches for the same owner and logical document, including the first switch.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> {}, "rag:" + owner + ":" + documentId);
        var versions = jdbc.query("""
                SELECT id FROM rag_documents WHERE owner_id IS NOT DISTINCT FROM CAST(? AS bigint)
                  AND document_id = ? AND document_version = ?
                  AND (owner_id IS NULL OR EXISTS (
                      SELECT 1 FROM users WHERE id = rag_documents.owner_id AND deleted_at IS NULL
                  ))
                FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), owner, documentId, version);
        if (versions.isEmpty()) throw new NotFoundException("Document version not found");
        UUID key = versions.getFirst();
        boolean complete = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT count(*) = ? AND max(c.chunk_index) = ? AND count(e.chunk_id) = ?
                FROM rag_document_chunks c
                LEFT JOIN rag_chunk_embeddings e ON e.chunk_id = c.id AND e.provider = ?
                    AND e.model = ? AND e.model_revision = ? AND e.preprocessing_version = ?
                    AND vector_norm(e.embedding) > 0
                WHERE c.document_id = ?
                """, Boolean.class, count, count - 1, count,
                identity.get(0), identity.get(1), identity.get(2), identity.get(3), key));
        if (!complete) throw new ConflictException("Document version does not have the expected embedded chunks");
        jdbc.update("""
                UPDATE rag_documents SET active = FALSE
                WHERE owner_id IS NOT DISTINCT FROM CAST(? AS bigint) AND document_id = ? AND active AND id <> ?
                """, owner, documentId, key);
        jdbc.update("UPDATE rag_documents SET active = TRUE, expected_chunk_count = ? WHERE id = ?", count, key);
        if (owner == null) {
            // Keep the latest public filing for the same ticker and form. Other forms stay searchable.
            jdbc.update("""
                    UPDATE rag_documents SET active = FALSE
                    WHERE owner_id IS NULL AND active AND id <> ? AND source_id = 'sec-edgar'
                      AND metadata -> 'origin' ->> 'ticker' = (
                          SELECT metadata -> 'origin' ->> 'ticker' FROM rag_documents WHERE id = ?)
                      AND metadata -> 'origin' ->> 'filing_form' = (
                          SELECT metadata -> 'origin' ->> 'filing_form' FROM rag_documents WHERE id = ?)
                      AND (SELECT metadata -> 'origin' ->> 'ticker' FROM rag_documents WHERE id = ?) IS NOT NULL
                      AND (SELECT metadata -> 'origin' ->> 'filing_form' FROM rag_documents WHERE id = ?) IS NOT NULL
                    """, key, key, key, key, key);
        }
    }

    private static Long requester(JsonNode body) {
        JsonNode owner = body.path("owner_id");
        if (owner.isNull() || owner.isMissingNode()) return null;
        long value = owner.asLong(-1);
        require(owner.isIntegralNumber() && owner.bigIntegerValue().bitLength() <= 63 && value > 0);
        return value;
    }

    private static List<String> identity(JsonNode body) {
        JsonNode embedding = body.path("embedding");
        require(positiveInt(embedding.path("dimensions")) == DIMENSIONS);
        return List.of(field(embedding, "provider", 64), field(embedding, "model", 160),
                field(embedding, "model_revision", 160), field(embedding, "preprocessing_version", 160));
    }

    private static String queryVector(JsonNode node) {
        require(node.isArray() && node.size() == DIMENSIONS);
        var values = new ArrayList<Float>(DIMENSIONS);
        double squares = 0;
        for (JsonNode value : node) {
            float coordinate = (float) value.asDouble();
            require(value.isNumber() && Float.isFinite(coordinate));
            values.add(coordinate);
            squares += (double) coordinate * coordinate;
        }
        require(squares > 0);
        double norm = Math.sqrt(squares);
        var vector = new StringJoiner(",", "[", "]");
        for (float value : values) vector.add(Float.toString((float) (value / norm)));
        return vector.toString();
    }

    private static int positiveInt(JsonNode node) {
        long value = node.asLong(-1);
        require(node.isIntegralNumber() && node.bigIntegerValue().bitLength() <= 31 && value > 0);
        return (int) value;
    }

    private static String digest(JsonNode node, String name) {
        String value = field(node, name, 64);
        require(value.matches("[0-9a-f]{64}"));
        return value;
    }

    private static String field(JsonNode node, String name, int length) {
        JsonNode field = node.path(name);
        require(field.isString());
        String value = field.asString();
        require(!value.isBlank() && value.length() <= length && value.indexOf(0) < 0);
        return value;
    }

    private static void require(boolean valid) {
        if (!valid) throw new BadRequestException("Invalid RAG retrieval payload");
    }
}
