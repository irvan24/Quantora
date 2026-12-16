package com.quantora.backend.conversation.dto;

import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

public final class CitationMetadata {
    private static final Set<String> TYPES = Set.of("web_publication", "sec_filing_document",
            "sec_filing_attachment", "financial_data", "indexed_document");
    private static final Set<String> FIELDS = Set.of("number", "sourceId", "sourceName", "type", "provider", "title",
            "url", "publicationDate", "retrievedAt", "documentIdentifier", "originalPublisher", "observations", "passages");
    private static final Set<String> OBSERVATION = Set.of("symbol", "metric", "reportingPeriod", "observationDate",
            "currency", "unit", "methodology");

    private static final Set<String> PASSAGE = Set.of("evidenceId", "chunkId", "documentVersion", "section", "page");

    private static final Pattern MARKER = Pattern.compile("\\[([1-9][0-9]?)\\]\\(#sapio-cite-([1-9][0-9]?)\\)");

    public static boolean matchesAnswer(String answer, JsonNode citations) {
        var matcher = MARKER.matcher(answer);
        int expectedCount = citations == null ? 0 : citations.size();
        var seen = new HashSet<Integer>();
        while (matcher.find()) {
            int number = Integer.parseInt(matcher.group(1));
            if (!matcher.group(1).equals(matcher.group(2)) || number > expectedCount) return false;
            if (seen.add(number) && number != seen.size()) return false;
        }
        return seen.size() == expectedCount;
    }

    private CitationMetadata() {}

    public static boolean valid(JsonNode citations) {
        if (!citations.isArray() || citations.size() > 15 || citations.toString().length() > 16_000) return false;
        int expected = 1;
        for (var item : citations) {
            if (!item.isObject() || !item.path("number").isIntegralNumber() || item.path("number").intValue() != expected++
                    || !item.path("sourceId").asString("").matches("[a-z][a-z0-9-]{0,62}")
                    || !TYPES.contains(item.path("type").asString(""))
                    || !text(item.path("sourceName")) || !text(item.path("title")) || !text(item.path("provider"))) {
                return false;
            }
            boolean financial = item.path("type").asString().equals("financial_data");
            boolean indexed = item.path("type").asString().equals("indexed_document");
            boolean learn = indexed && "sapios-learn".equals(item.path("sourceId").asString());
            if (financial ? (item.has("url") || !"fmp".equals(item.path("sourceId").asString()))
                    : (item.has("url") ? !safeUrl(item.path("url").asString("")) : !learn)) return false;
            if (indexed && (!hash(item.path("documentIdentifier")) || !validPassages(item.path("passages")))) {
                return false;
            }
            for (var field : item.properties()) {
                if (!FIELDS.contains(field.getKey())) return false;
                if (field.getKey().equals("observations")) {
                    if (!field.getValue().isArray() || !financial || field.getValue().size() > 15) return false;
                    for (var row : field.getValue()) {
                        if (!row.isObject()) return false;
                        for (var detail : row.properties()) {
                            if (!OBSERVATION.contains(detail.getKey()) || !text(detail.getValue())) return false;
                        }
                    }
                } else if (field.getKey().equals("passages")) {
                    if (!indexed) return false;
                } else if (!field.getKey().equals("number") && !text(field.getValue())) return false;
            }
        }
        return true;
    }

    private static boolean validPassages(JsonNode passages) {
        if (!passages.isArray() || passages.isEmpty() || passages.size() > 15) return false;
        String version = passages.get(0).path("documentVersion").asString("");
        var ids = new HashSet<String>();
        for (var entry : passages) {
            var id = entry.path("evidenceId");
            if (!entry.isObject() || !id.isString() || !id.asString().matches("doc-[a-f0-9]{64}")
                    || !ids.add(id.asString()) || !hash(entry.path("chunkId")) || !hash(entry.path("documentVersion"))
                    || !version.equals(entry.path("documentVersion").asString())) return false;
            for (var field : entry.properties()) {
                if (!PASSAGE.contains(field.getKey())) return false;
                var value = field.getValue();
                if (field.getKey().equals("section") && !text(value)) return false;
                if (field.getKey().equals("page")
                        && (!value.isIntegralNumber() || value.bigIntegerValue().bitLength() > 31 || value.intValue() < 1)) return false;
            }
        }
        return true;
    }

    private static boolean hash(JsonNode node) {
        return node.isString() && node.asString().matches("[a-f0-9]{64}");
    }

    private static boolean text(JsonNode node) {
        return node.isString() && !node.asString().isBlank() && node.asString().length() <= 384
                && node.asString().codePoints().noneMatch(Character::isISOControl);
    }

    private static boolean safeUrl(String raw) {
        try {
            var uri = URI.create(raw);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null
                    && host.matches("(?:[a-z0-9-]+\\.)+[a-z][a-z0-9-]*") && host.equals(uri.getRawAuthority())
                    && uri.getRawFragment() == null && (uri.getRawQuery() == null
                    || ("fred.stlouisfed.org".equals(host) && uri.getRawPath().matches("/series/[a-zA-Z0-9_.-]+")
                    && uri.getRawQuery().matches("(?:cosd|coed|fq|units)=[a-zA-Z0-9._-]{1,48}(?:&(?:cosd|coed|fq|units)=[a-zA-Z0-9._-]{1,48})*")));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
