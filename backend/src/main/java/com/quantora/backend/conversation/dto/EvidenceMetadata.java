package com.quantora.backend.conversation.dto;

import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Set;

public final class EvidenceMetadata {

    private static final Set<String> ROLES = Set.of("retrieved", "in_context", "cited");
    private static final Set<String> TYPES = Set.of("web_publication", "sec_filing_document",
            "sec_filing_attachment", "financial_data", "indexed_document");
    private static final Set<String> FIELDS = Set.of("evidenceId", "role", "sourceId", "sourceName", "provider", "type",
            "title", "url", "ticker", "company", "section", "page", "publicationDate", "fiscalPeriod",
            "documentIdentifier", "chunkId", "documentVersion", "snapshot", "snapshotAllowed", "relevance",
            "retrievalScore", "rerankScore", "citationNumber");

    private EvidenceMetadata() {}

    public static boolean valid(JsonNode evidence) {
        if (evidence == null || evidence.isNull() || evidence.isMissingNode()) return true;
        if (!evidence.isArray() || evidence.size() > 24 || evidence.toString().length() > 48_000) return false;
        var ids = new HashSet<String>();
        short ordinal = 0;
        for (var item : evidence) {
            ordinal++;
            if (!item.isObject() || !ROLES.contains(item.path("role").asString(""))
                    || !TYPES.contains(item.path("type").asString(""))
                    || !(item.path("evidenceId").asString("").matches("doc-[a-f0-9]{64}")
                    || item.path("evidenceId").asString("").matches("[a-z0-9-]{2,32}:[A-Za-z0-9._-]{8,90}"))
                    || !ids.add(item.path("evidenceId").asString())
                    || !item.path("sourceId").asString("").matches("[a-z][a-z0-9-]{0,62}")
                    || !text(item.path("sourceName"), 384) || !text(item.path("provider"), 64)
                    || !text(item.path("title"), 384)
                    || !item.path("snapshotAllowed").isBoolean()) {
                return false;
            }
            boolean allowed = item.path("snapshotAllowed").asBoolean();
            boolean indexed = "indexed_document".equals(item.path("type").asString());
            boolean parallel = "parallel".equals(item.path("provider").asString());
            boolean financial = "financial_data".equals(item.path("type").asString());
            // EDGAR reads and Parallel discoveries may identify the same filing.
            // Only a direct SEC read may carry a stored excerpt.
            boolean secSnapshot = "sec_filing_document".equals(item.path("type").asString())
                    && "sec-edgar".equals(item.path("sourceId").asString())
                    && "SEC_EDGAR".equals(item.path("provider").asString(""));
            if (allowed != secSnapshot || (indexed || parallel || financial) && item.has("snapshot")) return false;
            if (item.has("snapshot") && (!allowed || !text(item.path("snapshot"), 1400))) return false;
            if (item.has("citationNumber") && (!item.path("citationNumber").isIntegralNumber()
                    || item.path("citationNumber").asInt() < 1 || item.path("citationNumber").asInt() > 15)) {
                return false;
            }
            if ("cited".equals(item.path("role").asString()) && !item.has("citationNumber")) return false;
            if (item.has("page") && (!item.path("page").isIntegralNumber() || item.path("page").asInt() < 1)) return false;
            if (item.has("url") && !safeUrl(item.path("url").asString(""))) return false;
            if (item.has("publicationDate") && !isoDate(item.path("publicationDate").asString(""))) return false;
            if (item.has("retrievalScore") && !item.path("retrievalScore").isNumber()) return false;
            if (item.has("rerankScore") && !item.path("rerankScore").isNumber()) return false;
            if (indexed && (!hash(item.path("documentIdentifier")) || !hash(item.path("chunkId"))
                    || !hash(item.path("documentVersion")))) return false;
            for (var field : item.properties()) {
                if (!FIELDS.contains(field.getKey())) return false;
                if (Set.of("page", "citationNumber", "snapshotAllowed", "retrievalScore", "rerankScore")
                        .contains(field.getKey())) continue;
                if (field.getKey().equals("snapshot") || field.getKey().equals("url")
                        || field.getKey().equals("publicationDate")) continue;
                if (!text(field.getValue(), field.getKey().equals("relevance") ? 280
                        : field.getKey().equals("section") ? 220
                        : field.getKey().equals("company") ? 200
                        : field.getKey().equals("ticker") || field.getKey().equals("fiscalPeriod") ? 32
                        : field.getKey().equals("evidenceId") ? 96 : 384)) return false;
            }
            if (ordinal > 24) return false;
        }
        return true;
    }

    public static boolean isoDate(String date) {
        if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return false;
        try {
            LocalDate.parse(date);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private static boolean hash(JsonNode node) {
        return node.isString() && node.asString().matches("[a-f0-9]{64}");
    }

    private static boolean text(JsonNode node, int max) {
        return node.isString() && !node.asString().isBlank() && node.asString().length() <= max
                && node.asString().codePoints().noneMatch(Character::isISOControl);
    }

    private static boolean safeUrl(String raw) {
        try {
            var uri = URI.create(raw);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null
                    && host.matches("(?:[a-z0-9-]+\\.)+[a-z][a-z0-9-]*") && host.equals(uri.getRawAuthority())
                    && uri.getRawFragment() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
