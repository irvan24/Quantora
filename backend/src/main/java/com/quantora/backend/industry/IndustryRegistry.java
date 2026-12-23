package com.quantora.backend.industry;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
class IndustryRegistry {
    private final List<Sector> sectors;
    private final Map<String, Industry> bySlug;
    private final Map<String, Profile> published;

    IndustryRegistry(ObjectMapper mapper) throws IOException {
        sectors = mapper.readValue(new ClassPathResource("industries/registry.json").getContentAsByteArray(),
                new TypeReference<List<Sector>>() {});
        var approvals = mapper.readValue(new ClassPathResource("industries/publication.json").getContentAsByteArray(),
                new TypeReference<Map<String, Approval>>() {});
        var industries = new HashMap<String, Industry>();
        var sectorIds = new java.util.HashSet<String>();
        var industryIds = new java.util.HashSet<String>();
        for (var sector : sectors) {
            if (!sectorIds.add(sector.id())) throw new IllegalStateException("Duplicate industry sector");
            for (var industry : sector.industries()) {
                if (!industry.slug().matches("[a-z0-9]+(?:-[a-z0-9]+)*") || !industryIds.add(industry.id())
                        || industries.putIfAbsent(industry.slug(), industry) != null) {
                    throw new IllegalStateException("Invalid or duplicate industry identity");
                }
            }
        }
        bySlug = Map.copyOf(industries);
        var releases = new HashMap<String, Profile>();
        for (var entry : approvals.entrySet()) {
            var industry = bySlug.get(entry.getKey());
            if (industry == null) throw new IllegalStateException("Publication without registered industry");
            var bytes = new ClassPathResource("industries/published/" + industry.slug() + ".json").getContentAsByteArray();
            releases.put(industry.slug(), approvedProfile(industry, entry.getValue(), bytes, mapper));
        }
        published = Map.copyOf(releases);
    }

    static Profile approvedProfile(Industry industry, Approval approval, byte[] bytes, ObjectMapper mapper) {
        if (approval.approvedBy() == null || approval.approvedBy().isBlank() || approval.approvedOn() == null
                || approval.reviewRef() == null || approval.reviewRef().isBlank()
                || approval.releaseRef() == null || approval.releaseRef().isBlank()
                || !sha256(bytes).equals(approval.sha256())) {
            throw new IllegalStateException("Missing approval or content digest mismatch for " + industry.slug());
        }
        var content = mapper.readValue(bytes, Profile.class);
        if (!industry.id().equals(content.industryId()) || content.version() < 1
                || content.version() != approval.version() || !"en".equals(content.language())) {
            throw new IllegalStateException("Published profile identity or version mismatch for " + industry.slug());
        }
        return content;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required", ex);
        }
    }

    List<Sector> sectors() { return sectors; }
    Industry find(String slug) { return bySlug.get(slug); }
    Profile published(String slug) { return published.get(slug); }

    record Sector(String id, String name, List<Industry> industries) {}
    record Industry(String id, String slug, String name, List<Association> companies) {}
    record Association(String cik, String symbol, String exchange, String sic, String sicSourceUrl,
                       String businessSourceUrl, LocalDate verifiedOn, String basis) {}
    record Approval(int version, String approvedBy, LocalDate approvedOn, String reviewRef, String releaseRef, String sha256) {}
    record Profile(String industryId, int version, String language, String overview, List<Topic> businessModels,
                   List<Topic> valueChain, List<Topic> keyDrivers, List<Topic> risks, List<Metric> metrics,
                   List<String> researchQuestions, List<Source> sources) {}
    record Topic(String title, String explanation) {}
    record Metric(String name, String definition, String interpretation, String limitation) {}
    record Source(String id, String publisher, String title, String url, String locator, LocalDate accessedOn) {}
}
