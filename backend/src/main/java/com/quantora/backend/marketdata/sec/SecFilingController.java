package com.quantora.backend.marketdata.sec;

import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.marketdata.internal.FinancialReadGrants;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/** Only verified catalogue identities and EDGAR submission rows can determine a network destination. */
@RestController
class SecFilingController {
    private final SecCompanyReferenceProvider directory;
    private final FinancialReadGrants grants;
    private final SecEdgarClient edgar;
    private final SecBusinessService policy;

    SecFilingController(SecCompanyReferenceProvider directory, FinancialReadGrants grants, SecEdgarClient edgar, SecBusinessService policy) {
        this.policy = policy;
        this.directory = directory;
        this.grants = grants;
        this.edgar = edgar;
    }

    record Request(String symbol, String form, Integer year, String periodEnd, String accession,
                   String section, String query, String mode) {}
    record Filing(String symbol, String company, String cik, String form, String accession, String document,
                  String periodEnd, String filed, String url) {}
    record Passage(String section, String text, int position) {}
    record Result(List<Filing> filings, List<String> sections, List<Passage> passages) {}

    @PostMapping("/internal/ai/financial/filings")
    ResponseEntity<?> read(@RequestHeader(value="X-Financial-Service-Key", required=false) String key,
                           @RequestHeader(value="X-Financial-Grant", required=false) String token,
                           @RequestHeader(value="X-Request-ID", required=false) String request,
                           @RequestHeader(value="X-Financial-Sequence", defaultValue="0") int sequence,
                           @RequestBody Request q) {
        if (!grants.authenticate(key) || !grants.consume(token, request, sequence)) return error(403, "not_authorized");
        final Request body = normalize(q);
        if (body.symbol == null || !body.symbol.matches("[A-Z0-9][A-Z0-9.-]{0,19}")
                || body.form == null || !body.form.matches("[A-Z0-9][A-Z0-9 -]{0,13}(/A)?")
                || body.year != null && (body.year < 1900 || body.year > 2200)
                || body.periodEnd != null && !body.periodEnd.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                || body.accession != null && !body.accession.matches("[0-9]{10}-[0-9]{2}-[0-9]{6}")
                || body.section == null || body.section.length() > 100 || body.query == null || body.query.length() > 240
                || !List.of("list", "read").contains(Objects.toString(body.mode, ""))) return error(400, "invalid_input");
        try {
            var rows = directory.lookup(List.of(body.symbol)).stream().filter(r -> r.canOpen() && body.symbol.equals(r.symbol())).toList();
            if (rows.size() != 1) return error(rows.isEmpty() ? 404 : 409, rows.isEmpty() ? "not_found" : "ambiguous_listing");
            var issuer = rows.getFirst();
            String cik = issuer.cik();
            var filings = edgar.submissions(cik).path("filings");
            var found = find(filings.path("recent"), body, cik, issuer.name());
            if (found.isEmpty() && (body.year != null || body.periodEnd != null || body.accession != null)) {
                int count = 0;
                for (var archive : filings.path("files")) {
                    if (count++ >= 2 || !grants.active(token)) break;
                    String name = archive.path("name").asString("");
                    if (!name.startsWith("CIK" + cik + "-submissions-")) break;
                    found = find(edgar.olderSubmissions(name), body, cik, issuer.name());
                    if (!found.isEmpty()) break;
                }
            }
            if (found.isEmpty()) return error(404, "not_found");
            Result data;
            if ("list".equals(body.mode)) data = new Result(found, List.of(), List.of());
            else {
                Filing f = found.getFirst();
                if (!grants.active(token)) return error(403, "not_authorized");
                if (!policy.canReuse(cik)) return error(403, "not_authorized");
                if (!f.document.toLowerCase(Locale.ROOT).matches(".*[.]x?html?")) return error(404, "not_found");
                data = extract(f, body, SecBusinessExtractor.blocks(edgar.filing(cik, f.accession, f.document)));
            }
            if (!grants.active(token)) return error(403, "not_authorized");
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status", "available",
                    "provider", "SEC_EDGAR", "retrievedAt", Instant.now().toString(), "data", data));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return error(503, "provider_unavailable");
        } catch (IOException | RuntimeException unavailable) {
            return error(503, "provider_unavailable");
        }
    }

    private static ResponseEntity<?> error(int code, String message) {
        return ResponseEntity.status(code).cacheControl(CacheControl.noStore()).body(Map.of("error", message));
    }

    static Request normalize(Request q) {
        if (q == null || q.form == null) return q;
        String symbol = q.symbol;
        try {
            if (symbol != null) symbol = InstrumentSymbols.normalize(symbol);
        } catch (RuntimeException ignored) {
            symbol = q.symbol;
        }
        String mode = q.mode == null || q.mode.isBlank() ? "read" : q.mode;
        String compact = q.form.trim().toUpperCase(Locale.ROOT).replace(" ", "");
        String form = switch (compact) {
            case "10K", "10-K" -> "10-K";
            case "10KA", "10-K/A" -> "10-K/A";
            case "10Q", "10-Q" -> "10-Q";
            case "10QA", "10-Q/A" -> "10-Q/A";
            case "8K", "8-K" -> "8-K";
            case "8KA", "8-K/A" -> "8-K/A";
            case "20F", "20-F" -> "20-F";
            case "20FA", "20-F/A" -> "20-F/A";
            case "6K", "6-K" -> "6-K";
            case "6KA", "6-K/A" -> "6-K/A";
            case "40F", "40-F" -> "40-F";
            case "DEF14A", "DEF 14A" -> "DEF 14A";
            default -> q.form.trim();
        };
        if (form.equals(q.form) && Objects.equals(symbol, q.symbol) && mode.equals(q.mode)) return q;
        return new Request(symbol, form, q.year, q.periodEnd, q.accession, q.section, q.query, mode);
    }

    static List<Filing> find(JsonNode rows, Request q, String cik, String name) {
        var found = new ArrayList<Filing>();
        for (int i = 0; i < rows.path("form").size() && found.size() < 5; i++) {
            if (!q.form.equals(rows.path("form").path(i).asString(""))) continue;
            String accession = rows.path("accessionNumber").path(i).asString("");
            String doc = rows.path("primaryDocument").path(i).asString("");
            String period = rows.path("reportDate").path(i).asString("");
            String filed = rows.path("filingDate").path(i).asString("");
            if (q.accession != null && !q.accession.equals(accession) || q.periodEnd != null && !q.periodEnd.equals(period)) continue;
            LocalDate filingDate = LocalDate.parse(filed);
            LocalDate end = period.isEmpty() ? filingDate : LocalDate.parse(period);
            if (q.year != null && q.year != end.getYear()) continue;
            found.add(new Filing(q.symbol, name, cik, q.form, accession, doc, period, filed,
                    SecEdgarClient.filingUrl(cik, accession, doc)));
        }
        return List.copyOf(found);
    }

    private static final Pattern ITEM = Pattern.compile("(?i)^(?:part\\s+[ivx]+[ .:-]*)?item\\s+\\d{1,2}(?:[.]\\d{2}|[a-z])?\\b.*");
    private static final Pattern BOILERPLATE = Pattern.compile(
            "(?i)\\b(?:table of contents|forward[- ]looking statements?|commission file number|"
                    + "indicate by check mark|exact name of registrant|securities registered pursuant|"
                    + "securities and exchange commission|"
                    + "cross[- ]reference|index to (?:financial statements|exhibits)|"
                    + "information required by this item is incorporated|united states securities and exchange)\\b");
    private static String words(String text) {
        String folded = java.text.Normalizer.normalize(text.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return folded.replaceAll("[^a-z0-9]+", " ").strip();
    }

    private static final String[][] GLOSS = {
            {"risque", "risk"}, {"chiffre", "revenue"}, {"vente", "sales"}, {"liquidite", "liquidity"},
            {"tresorerie", "cash"}, {"marge", "margin"}, {"demande", "demand"}, {"approvisionnement", "supply"},
            {"passif", "liabilities"}, {"actif", "assets"}, {"dividende", "dividend"}, {"rachat", "repurchase"},
            {"endettement", "debt"}, {"concurrence", "competition"}, {"reglementation", "regulation"},
            {"litige", "litigation"}, {"recherche", "research"}, {"client", "customer"}, {"fournisseur", "supplier"},
            {"trafic", "traffic"}, {"trafic", "guest"}, {"traffic", "guest"},
            {"concurrence", "competition"}, {"volume", "volume"}, {"comparable", "comparable"}
    };

    static String bilingual(String query) {
        String q = words(query);
        var extra = new StringBuilder();
        for (String[] pair : GLOSS) {
            if (q.contains(pair[0]) && !q.contains(pair[1])) extra.append(' ').append(pair[1]);
            if (q.contains(pair[1]) && !q.contains(pair[0])) extra.append(' ').append(pair[0]);
        }
        return extra.toString();
    }

    static int topicBoost(String heading, String query) {
        String h = words(heading);
        String q = words(query);
        if (q.matches(".*\\b(risk|risque)s?\\b.*") && h.contains("item 1a")) return 4;
        if (q.matches(".*\\b(business|activit|segment)s?\\b.*") && h.matches(".*item 1\\b.*") && !h.contains("1a")) return 3;
        if (q.matches(".*\\b(liquidity|cash|discussion|md&a|item 7|margin|marge|volume|traffic|trafic|"
                + "comparable|same store|competition|concurren)\\b.*") && h.contains("item 7")) return 4;
        if (q.matches(".*\\b(compet|concurren)\\b.*") && h.matches(".*item 1\\b.*") && !h.contains("1a")) return 3;
        if (q.matches(".*\\b(financial statements?|etats? financiers?)\\b.*") && h.contains("item 8")) return 4;
        return 0;
    }

    static Result extract(Filing filing, Request q, List<SecBusinessExtractor.Block> blocks) {
        String heading = "";
        var terms = Arrays.stream((bilingual(q.query) + " " + words(q.query)).split(" "))
                .filter(w -> w.length() >= 3).distinct().limit(24).toList();
        var headings = new LinkedHashSet<String>();
        record Hit(Passage passage, int score) {}
        var hits = new ArrayList<Hit>();
        int position = 0;
        boolean requested = q.section != null && !q.section.isBlank();
        for (var block : blocks) {
            String text = block.text();
            if (text == null) continue;
            if (itemHeading(text)) {
                heading = text;
                if (headings.size() < 24) headings.add(text.substring(0, Math.min(110, text.length())));
                continue;
            }
            if (text.length() < 32) continue;
            boolean within = requested && sectionMatches(heading, q.section);
            if (requested && !within) continue;
            String headingWords = words(heading);
            for (int start = 0; start < Math.min(text.length(), 7200); start += 1000) {
                String snippet = clipSnippet(text, start, 1200);
                if (snippet.length() < 32) continue;
                if (requested) {
                    hits.add(new Hit(new Passage(heading, snippet, position), 1));
                    position++;
                    continue;
                }
                String normalized = " " + words(snippet) + " ";
                String headingTokens = " " + headingWords + " ";
                int score = (int) terms.stream().filter(w -> normalized.contains(" " + w + " ")
                        || headingTokens.contains(" " + w + " ")).count();
                score += topicBoost(heading, q.query);
                if (heading.isBlank() && (BOILERPLATE.matcher(normalized).find() || BOILERPLATE.matcher(headingWords).find())) {
                    score -= 4;
                    if (position < 3) score -= 3;
                }
                hits.add(new Hit(new Passage(heading, snippet, position), score));
                position++;
            }
        }
        if (requested) {
            var best = hits.stream().limit(5).map(Hit::passage).toList();
            return new Result(List.of(filing), List.copyOf(headings), best);
        }
        hits.sort(Comparator.comparingInt(Hit::score).reversed().thenComparingInt(hit -> hit.passage.position()));
        boolean positive = hits.stream().anyMatch(hit -> hit.score() > 0);
        boolean usable = hits.stream().anyMatch(hit -> hit.score() >= 0);
        var best = hits.stream()
                .filter(hit -> positive ? hit.score() > 0 : !usable || hit.score() >= 0)
                .limit(5)
                .map(Hit::passage).toList();
        return new Result(List.of(filing), List.copyOf(headings), best);
    }

    static boolean itemHeading(String text) {
        if (text == null || text.length() > 220) return false;
        if (ITEM.matcher(text).matches()) return true;
        String compact = text.replaceAll("[\\s\\p{Z}]+", "").toLowerCase(Locale.ROOT);
        return compact.matches("(?:part[ivx]+)?item(?:1[0-6]|[1-9][a-c]?)[.:-].+");
    }

    static boolean sectionMatches(String heading, String requested) {
        if (heading == null || requested == null || requested.isBlank()) return false;
        String headingWords = " " + words(heading) + " ";
        String sectionWords = " " + words(requested) + " ";
        if (headingWords.contains(sectionWords)) return true;
        String headingItem = itemId(heading);
        String requestedItem = itemId(requested);
        return headingItem != null && headingItem.equals(requestedItem);
    }

    private static String itemId(String text) {
        var match = Pattern.compile("(?i)\\bitem\\s*(\\d{1,2}(?:\\.\\d{2}|[a-z])?)\\b").matcher(text);
        if (match.find()) return match.group(1).toLowerCase(Locale.ROOT);
        String compact = text.replaceAll("[\\s\\p{Z}]+", "").toLowerCase(Locale.ROOT);
        var compactMatch = Pattern.compile("item(\\d{1,2}(?:\\.\\d{2}|[a-z])?)").matcher(compact);
        return compactMatch.find() ? compactMatch.group(1) : null;
    }

    static String clipSnippet(String text, int start, int limit) {
        if (start > 0 && start < text.length() && text.charAt(start - 1) != ' ') {
            while (start < text.length() && text.charAt(start) != ' ') start++;
            while (start < text.length() && text.charAt(start) == ' ') start++;
        }
        int end = Math.min(start + limit, text.length());
        if (end < text.length()) {
            int space = text.lastIndexOf(' ', end);
            if (space >= start) end = space;
        }
        int look = end;
        while (look < text.length() && text.charAt(look) == ' ') look++;
        if (look < text.length() && figureChar(text.charAt(look))) {
            while (end > start && (figureChar(text.charAt(end - 1)) || text.charAt(end - 1) == ' ')) end--;
        }
        return text.substring(Math.min(start, text.length()), Math.max(start, end)).trim();
    }

    private static boolean figureChar(char value) {
        return Character.isDigit(value) || ".,%$".indexOf(value) >= 0;
    }
}
