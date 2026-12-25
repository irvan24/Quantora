package com.quantora.backend.conversation.dto;

import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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

    private static final Set<String> FILING = Set.of("cik", "accession", "form", "filingDate", "taxonomy", "concept",
            "unit", "url", "periodStart", "periodEnd");

    private static final Set<String> PASSAGE = Set.of("evidenceId", "chunkId", "documentVersion", "section", "page");

    private static final Pattern MARKER = Pattern.compile("\\[([1-9][0-9]?)\\]\\(#sapio-cite-([1-9][0-9]?)\\)");

    public static boolean matchesAnswer(String answer, JsonNode citations) {
        if (answer != null && answer.contains("[[cite:")) return false;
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
            boolean filingDoc = item.path("type").asString().equals("sec_filing_document")
                    || item.path("type").asString().equals("sec_filing_attachment");
            boolean learn = indexed && "sapios-learn".equals(item.path("sourceId").asString());
            boolean sec = financial && "sec-edgar".equals(item.path("sourceId").asString())
                    && "SEC_EDGAR".equals(item.path("provider").asString());
            if (financial) {
                if (sec ? !validSecObservations(item) : (item.has("url") || !"fmp".equals(item.path("sourceId").asString()))) {
                    return false;
                }
            } else if (item.has("url") ? !safeUrl(item.path("url").asString("")) : !learn) return false;
            if (indexed && (!hash(item.path("documentIdentifier")) || !validPassages(item.path("passages")))) {
                return false;
            }
            if (filingDoc && item.has("passages") && !validPassages(item.path("passages"), true)) {
                return false;
            }
            for (var field : item.properties()) {
                if (!FIELDS.contains(field.getKey())) return false;
                if (field.getKey().equals("observations")) {
                    if (!field.getValue().isArray() || !financial || field.getValue().size() > 15) return false;
                    for (var row : field.getValue()) {
                        if (!row.isObject()) return false;
                        for (var detail : row.properties()) {
                            if (sec && detail.getKey().equals("filings")) continue;
                            if (!OBSERVATION.contains(detail.getKey()) || !text(detail.getValue())) return false;
                        }
                    }
                } else if (field.getKey().equals("passages")) {
                    if (!indexed && !filingDoc) return false;
                } else if (!field.getKey().equals("number") && !text(field.getValue())) return false;
            }
        }
        return true;
    }

    private static boolean validSecObservations(JsonNode item) {
        var rows = item.path("observations");
        if (!rows.isArray() || rows.isEmpty() || rows.size() > 15) return false;
        for (var observation : rows) {
            var filings = observation.path("filings");
            if (!filings.isArray() || filings.isEmpty() || filings.size() > 4) return false;
            boolean primary = false;
            for (var filing : filings) {
                if (!filing.isObject()) return false;
                for (var field : filing.properties()) {
                    if (!FILING.contains(field.getKey()) || !text(field.getValue())) return false;
                }
                String cik = filing.path("cik").asString("");
                String accession = filing.path("accession").asString("");
                String url = filing.path("url").asString("");
                if (!cik.matches("[0-9]{10}") || Long.parseLong(cik) == 0
                        || !accession.matches("[0-9]{10}-[0-9]{2}-[0-9]{6}")
                        || !filing.path("form").asString("").matches("10-[KQ](/A)?")
                        || !"us-gaap".equals(filing.path("taxonomy").asString(""))
                        || !filing.path("concept").asString("").matches("[A-Za-z][A-Za-z0-9]{0,255}")
                        || !filing.path("unit").asString("").matches("[A-Z]{3}")
                        || !filing.path("unit").asString("").equals(observation.path("currency").asString(""))) {
                    return false;
                }
                String prefix = "https://www.sec.gov/Archives/edgar/data/" + Long.parseLong(cik)
                        + "/" + accession.replace("-", "") + "/";
                if (!url.startsWith(prefix) || !url.substring(prefix.length()).matches("[A-Za-z0-9._-]+\\.html?")) return false;
                try {
                    var end = isoDate(filing.path("periodEnd").asString(""));
                    var filed = isoDate(filing.path("filingDate").asString(""));
                    if (end.isAfter(filed) || (filing.has("periodStart")
                            && isoDate(filing.path("periodStart").asString("")).isAfter(end))) return false;
                } catch (DateTimeParseException ex) {
                    return false;
                }
                primary |= url.equals(item.path("url").asString(""))
                        && accession.equals(item.path("documentIdentifier").asString(""))
                        && filing.path("filingDate").asString("").equals(item.path("publicationDate").asString(""));
            }
            if (!primary) return false;
        }
        return true;
    }

    private static LocalDate isoDate(String date) {
        if (!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeParseException("Invalid ISO date", date, 0);
        return LocalDate.parse(date);
    }

    private static boolean validPassages(JsonNode passages) {
        return validPassages(passages, false);
    }

    private static boolean validPassages(JsonNode passages, boolean filing) {
        if (!passages.isArray() || passages.isEmpty() || passages.size() > 15) return false;
        String version = passages.get(0).path("documentVersion").asString("");
        var ids = new HashSet<String>();
        for (var entry : passages) {
            var id = entry.path("evidenceId");
            String evidenceId = id.asString("");
            boolean known = evidenceId.matches("doc-[a-f0-9]{64}")
                    || (filing && evidenceId.matches("sec-edgar:[a-f0-9]{64}"));
            if (!entry.isObject() || !id.isString() || !known
                    || !ids.add(evidenceId) || !hash(entry.path("chunkId")) || !hash(entry.path("documentVersion"))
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
