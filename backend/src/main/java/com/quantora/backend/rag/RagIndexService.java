package com.quantora.backend.rag;

import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.NotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;

@Service
public class RagIndexService {
    private static final int DIMENSIONS = 1024;
    private static final int MAX_BATCH = 32;
    private final JdbcTemplate jdbc;

    public RagIndexService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Receipt(UUID documentKey, int chunksInserted, int embeddingsInserted) {}

    @Transactional
    public Receipt index(JsonNode body) {
        JsonNode ownerField = body.path("owner_id");
        Long owner = ownerField.isMissingNode() || ownerField.isNull() ? null : positiveLong(ownerField);
        require(body.path("storage_authorized").isBoolean() && body.path("storage_authorized").asBoolean());

        JsonNode document = body.path("document");
        String id = hash(document, "id");
        String version = hash(document, "version");
        String contentHash = hash(document, "content_hash");
        hash(document, "raw_hash");
        hash(document, "config_version");
        text(document, "parser", 160);
        text(document, "parser_version", 160);
        JsonNode origin = document.path("origin");
        String source = text(origin, "source_id", 63);
        require(source.matches("[a-z][a-z0-9-]{0,62}"));
        text(origin, "title", 400);
        JsonNode canonicalUrl = document.path("canonical_url");
        String format = text(origin, "format", 16);
        JsonNode learn = document.path("learn");
        if (format.equals("learn")) {
            require(source.equals("sapios-learn") && canonicalUrl.isNull() && learn.isObject()
                    && positiveLong(learn.path("version")) > 0
                    && "published".equals(learn.path("publication_status").asString())
                    && "approved".equals(learn.path("approval_status").asString())
                    && learn.path("fixture").isBoolean() && !learn.path("fixture").asBoolean());
            for (String field : List.of("subject", "module", "lesson")) text(learn, field, 160);
        } else if (owner == null) {
            // Shared public SEC corpus. Private filings keep a positive owner.
            require(source.equals("sec-edgar") && format.equals("html")
                    && safeUrl(canonicalUrl) && safeUrl(origin.path("original_url")));
            text(origin, "ticker", 32);
            text(origin, "cik", 10);
            text(origin, "accession", 18);
            text(origin, "filing_form", 16);
            text(origin, "company", 400);
            require(origin.path("cik").asString().matches("[0-9]{1,10}")
                    && origin.path("accession").asString().matches("[0-9]{18}")
                    && origin.path("publication_date").isString());
        } else {
            // External content remains private to its owner. The credential holder attests storage rights.
            require(!source.equals("sapios-learn") && Set.of("html", "pdf").contains(format)
                    && safeUrl(canonicalUrl) && safeUrl(origin.path("original_url")));
        }

        JsonNode embedding = body.path("embedding");
        String provider = text(embedding, "provider", 64);
        String model = text(embedding, "model", 160);
        String revision = text(embedding, "model_revision", 160);
        String preprocessing = text(embedding, "preprocessing_version", 160);
        require(positiveLong(embedding.path("dimensions")) == DIMENSIONS);
        JsonNode entries = body.path("chunks");
        require(entries.isArray() && !entries.isEmpty() && entries.size() <= MAX_BATCH);

        if (owner != null && jdbc.query("SELECT id FROM users WHERE id = ? AND deleted_at IS NULL FOR SHARE",
                (rs, row) -> rs.getLong(1), owner).isEmpty()) {
            throw new NotFoundException("Document owner not found");
        }

        UUID key = documentKey(document, id, version, owner, contentHash, source);
        Integer expectedCount = jdbc.queryForObject(
                "SELECT expected_chunk_count FROM rag_documents WHERE id = ?", Integer.class, key);
        int chunks = 0;
        int embeddings = 0;
        var seen = new HashSet<String>();
        for (JsonNode entry : entries) {
            JsonNode chunk = entry.path("chunk");
            String chunkId = hash(chunk, "id");
            String hash = hash(chunk, "content_hash");
            JsonNode ordinal = chunk.path("index");
            require(seen.add(chunkId) && ordinal.isIntegralNumber() && ordinal.bigIntegerValue().signum() >= 0
                    && ordinal.bigIntegerValue().bitLength() <= 31);
            if (expectedCount != null && ordinal.asLong() >= expectedCount) {
                throw new ConflictException("Cannot extend a finalized document version");
            }
            require(id.equals(chunk.path("document_id").asString()) && version.equals(chunk.path("document_version").asString())
                    && source.equals(chunk.path("source_id").asString()) && canonicalUrl.equals(chunk.path("canonical_url")));
            String content = text(chunk, "text", 65_536);
            require(hash.equals(sha256(content)) && positiveLong(chunk.path("token_count")) > 0
                    && chunk.path("overlap_tokens").isIntegralNumber() && chunk.path("overlap_tokens").bigIntegerValue().bitLength() <= 63
                    && chunk.path("overlap_tokens").asLong(-1) >= 0
                    && chunk.path("overlap_tokens").asLong() <= chunk.path("token_count").asLong()
                    && Set.of("text", "list", "table", "pdf_text").contains(chunk.path("kind").asString("")));
            String vector = vector(entry.path("vector"));
            ObjectNode metadata = ((ObjectNode) chunk).deepCopy();
            metadata.remove("text");

            UUID chunkKey = UUID.randomUUID();
            if (jdbc.update("""
                    INSERT INTO rag_document_chunks(id,document_id,chunk_id,chunk_index,content_hash,content,metadata)
                    VALUES (?,?,?,?,?,?,CAST(? AS jsonb)) ON CONFLICT DO NOTHING
                    """, chunkKey, key, chunkId, ordinal.asInt(), hash, content, metadata.toString()) == 1) {
                chunks++;
            } else {
                var existing = jdbc.query("""
                        SELECT id FROM rag_document_chunks WHERE document_id = ? AND chunk_id = ?
                        AND chunk_index = ? AND content_hash = ? AND content = ? AND metadata = CAST(? AS jsonb)
                        """, (rs, row) -> rs.getObject(1, UUID.class), key, chunkId, ordinal.asInt(), hash, content, metadata.toString());
                if (existing.isEmpty()) throw new ConflictException("Chunk identity conflicts with indexed content");
                chunkKey = existing.getFirst();
            }
            if (jdbc.update("""
                    INSERT INTO rag_chunk_embeddings(chunk_id,provider,model,model_revision,preprocessing_version,embedding)
                    VALUES (?,?,?,?,?,CAST(? AS vector(1024))) ON CONFLICT DO NOTHING
                    """, chunkKey, provider, model, revision, preprocessing, vector) == 1) {
                embeddings++;
            } else if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT embedding = CAST(? AS vector(1024)) FROM rag_chunk_embeddings
                    WHERE chunk_id = ? AND provider = ? AND model = ? AND model_revision = ? AND preprocessing_version = ?
                    """, Boolean.class, vector, chunkKey, provider, model, revision, preprocessing))) {
                throw new ConflictException("Embedding already exists with different coordinates for this revision");
            }
        }
        return new Receipt(key, chunks, embeddings);
    }

    private UUID documentKey(JsonNode document, String id, String version, Long owner, String hash, String source) {
        UUID key = UUID.randomUUID();
        if (jdbc.update("""
                INSERT INTO rag_documents(id,document_id,document_version,owner_id,content_hash,source_id,metadata)
                VALUES (?,?,?,?,?,?,CAST(? AS jsonb)) ON CONFLICT DO NOTHING
                """, key, id, version, owner, hash, source, document.toString()) == 1) return key;
        // A re-ingestion can change raw bytes or acquisition timestamps without changing the version.
        var existing = jdbc.query("""
                SELECT id FROM rag_documents WHERE owner_id IS NOT DISTINCT FROM CAST(? AS bigint)
                AND document_id = ? AND document_version = ? AND content_hash = ? AND source_id = ?
                AND (metadata - 'raw_hash' - 'ingested_at' - 'origin') =
                    (CAST(? AS jsonb) - 'raw_hash' - 'ingested_at' - 'origin')
                AND ((metadata -> 'origin') - 'retrieved_at' - 'original_url') =
                    ((CAST(? AS jsonb) -> 'origin') - 'retrieved_at' - 'original_url')
                FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), owner, id, version, hash, source, document.toString(), document.toString());
        if (existing.isEmpty()) throw new ConflictException("Document version conflicts with indexed provenance");
        return existing.getFirst();
    }

    private static long positiveLong(JsonNode value) {
        require(value.isIntegralNumber() && value.bigIntegerValue().bitLength() <= 63 && value.asLong() > 0);
        return value.asLong();
    }

    private static String vector(JsonNode node) {
        require(node.isArray() && node.size() == DIMENSIONS);
        var values = new StringJoiner(",", "[", "]");
        boolean nonzero = false;
        for (JsonNode value : node) {
            require(value.isNumber());
            float number = (float) value.asDouble();
            require(Float.isFinite(number));
            nonzero |= number != 0;
            values.add(Float.toString(number));
        }
        // An immutable zero vector can never be activated or replaced on retry.
        require(nonzero);
        return values.toString();
    }

    private static String sha256(String content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static boolean safeUrl(JsonNode node) {
        if (!node.isString() || node.asString().length() > 384) return false;
        try {
            URI uri = URI.create(node.asString());
            return "https".equals(uri.getScheme()) && uri.getHost() != null
                    && uri.getHost().matches("(?:[a-zA-Z0-9-]+\\.)+[a-zA-Z][a-zA-Z0-9-]*")
                    && uri.getRawUserInfo() == null && uri.getPort() == -1;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String hash(JsonNode node, String field) {
        String value = text(node, field, 64);
        require(value.matches("[0-9a-f]{64}"));
        return value;
    }

    private static String text(JsonNode node, String field, int maxLength) {
        JsonNode value = node.path(field);
        require(value.isString());
        String text = value.asString();
        require(!text.isBlank() && text.length() <= maxLength && text.indexOf(0) < 0);
        return text;
    }

    private static void require(boolean valid) {
        if (!valid) throw new BadRequestException("Invalid document indexing payload");
    }
}
