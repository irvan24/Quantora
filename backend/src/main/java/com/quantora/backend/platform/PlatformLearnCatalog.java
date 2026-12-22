package com.quantora.backend.platform;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
class PlatformLearnCatalog {
    private static final Logger log = LoggerFactory.getLogger(PlatformLearnCatalog.class);
    private static final java.util.Map<String, String> LEARN_TERMS = java.util.Map.of(
            "interets? composes?", "compound interest", "fonds indiciels?", "index fund",
            "index funds", "index fund", "analyse financiere", "financial analysis",
            "etats financiers", "financial statements", "obligations?", "bonds",
            "valorisation", "valuation", "analyser (?:une|l') ?entreprise", "financial analysis");
    private final ObjectMapper json;
    private final Path root;
    private final Path courses;
    private final boolean preview;
    private final boolean enabled;

    private record Entry(String kind, int order, PlatformRegistry.Card card, List<String> prerequisites) {}

    PlatformLearnCatalog(ObjectMapper json, Environment environment,
                         @Value("${SAPIO_PLATFORM_CONTENT_ROOT:}") String root,
                         @Value("${LEARN_DRAFT_PREVIEW:false}") boolean preview) {
        this.json = json;
        this.root = Path.of(root.isBlank() ? "../content-studio" : root).toAbsolutePath().normalize();
        this.courses = this.root.resolve("courses");
        this.preview = preview && environment.acceptsProfiles(Profiles.of("dev"));
        this.enabled = this.preview || !root.isBlank();
    }

    boolean available() {
        return !entries().isEmpty();
    }

    boolean glossaryAvailable() {
        if (!enabled) return false;
        try {
            for (var term : read(root.resolve("glossary/terms.json")).path("terms")) {
                String status = term.path("reviewStatus").asString();
                if (slug(term.path("id").asString()) && ("published".equals(status) || "approved".equals(status)
                        || (preview && "draft".equals(status)))) return true;
            }
        } catch (IOException | tools.jackson.core.JacksonException ex) {
            log.warn("platform_glossary_unavailable");
        }
        return false;
    }

    PlatformRegistry.Card find(String id) {
        return find(id, null);
    }

    PlatformRegistry.Card find(String id, String kind) {
        if (!slug(id)) return null;
        var matches = entries().stream().filter(entry -> (entry.card().resourceId().equals("learn:" + id)
                || ("lesson".equals(kind) && entry.card().route().endsWith("/" + id)))
                && (kind == null || kind.equals(entry.kind()))).toList();
        return matches.size() == 1 ? matches.getFirst().card() : null;
    }

    List<PlatformRegistry.Card> subjects() {
        return entries().stream().filter(entry -> entry.kind().equals("subject"))
                .sorted(java.util.Comparator.comparingInt(Entry::order)).limit(3)
                .map(Entry::card).toList();
    }

    PlatformRegistry.Card beginner() {
        var entries = entries();
        return entries.stream().filter(entry -> entry.kind().equals("module") &&
                entry.card().detail().startsWith("Beginner")).sorted(java.util.Comparator.comparingInt(Entry::order)).map(Entry::card).findFirst().orElse(null);
    }

    PlatformRegistry.Card relevantCourse(String question, boolean beginner) {
        return ranked(entries(), question, beginner, false).stream().findFirst().map(Entry::card).orElse(null);
    }

    List<PlatformRegistry.LearnResult> search(String query, boolean beginner) {
        var entries = entries();
        var byId = new java.util.HashMap<String, Entry>();
        entries.forEach(entry -> byId.putIfAbsent(entry.card().resourceId(), entry));
        var results = new java.util.LinkedHashSet<PlatformRegistry.Card>();
        for (var entry : ranked(entries, catalogTerms(query), beginner, true).stream().limit(5).toList()) {
            results.add(entry.card());
        }
        // Include visible prerequisites when room permits so the model can propose a sequence.
        for (var card : List.copyOf(results)) {
            var prerequisites = new java.util.LinkedHashSet<PlatformRegistry.Card>();
            collectPrerequisites(byId.get(card.resourceId()), byId, new java.util.HashSet<>(), prerequisites);
            prerequisites.stream().filter(item -> !item.equals(card)).limit(7 - results.size()).forEach(results::add);
        }
        return results.stream().map(card -> {
            var entry = byId.get(card.resourceId());
            return new PlatformRegistry.LearnResult(card.resourceId(), card.title(), entry.kind(), card.detail(),
                    card.learnMetadata().topics().stream().limit(4).toList(),
                    entry.prerequisites().stream().map(id -> "learn:" + id).filter(byId::containsKey).toList());
        }).toList();
    }

    List<String> orderSelection(List<String> ids) {
        var entriesById = new java.util.HashMap<String, Entry>();
        for (var entry : entries()) {
            String id = entry.card().resourceId();
            if (!ids.contains(id)) continue;
            if (entriesById.putIfAbsent(id, entry) != null) return List.of();
        }
        if (entriesById.size() != ids.size()) return List.of();
        var ordered = new java.util.LinkedHashSet<PlatformRegistry.Card>();
        var seen = new java.util.HashSet<String>();
        ids.forEach(id -> collectPrerequisites(entriesById.get(id), entriesById, seen, ordered));
        return ordered.stream().map(PlatformRegistry.Card::resourceId).toList();
    }

    private record Ranked(Entry entry, int score) {}

    private static List<Entry> ranked(List<Entry> entries, String query, boolean beginner, boolean partialTitle) {
        String words = searchable(query);
        String phrase = singularWords(words).strip();
        var matches = new ArrayList<Ranked>();
        for (Entry entry : entries) {
            var card = entry.card();
            String title = searchable(card.title()).strip();
            String slug = searchable(card.route().substring(card.route().lastIndexOf('/') + 1)).strip();
            int score = Math.max(match(words, title, 4), match(words, slug, 4));
            if (partialTitle) {
                String singularTitle = singularWords(" " + title + " ");
                String singularSlug = singularWords(" " + slug + " ");
                score = Math.max(score, match(" " + phrase + " ", singularSlug.strip(), 4));
                if (phrase.length() >= 3 && (singularTitle.contains(" " + phrase + " ")
                        || singularSlug.contains(" " + phrase + " "))) {
                    score = Math.max(score, 10 * phrase.split(" ").length + 3);
                }
            }
            if (entry.kind().equals("lesson")) {
                for (String keyword : card.learnMetadata().topics()) {
                    score = Math.max(score, match(words, searchable(keyword).strip(), 2));
                }
                for (String term : card.learnMetadata().glossaryTerms()) {
                    score = Math.max(score, match(words, searchable(term).strip(), 1));
                }
            }
            if (score == 0) continue;
            if (beginner && card.detail().toLowerCase(java.util.Locale.ROOT).startsWith("beginner")) score++;
            matches.add(new Ranked(entry, score));
        }
        return matches.stream().sorted(java.util.Comparator.comparingInt(Ranked::score).reversed()
                .thenComparingInt(item -> item.entry().order())).map(Ranked::entry).toList();
    }

    static String catalogTerms(String text) {
        text = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT);
        for (var term : LEARN_TERMS.entrySet()) {
            text = text.replaceAll("\\b(?:" + term.getKey() + ")\\b", term.getValue());
        }
        return text;
    }

    private static String searchable(String text) {
        return " " + text.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip() + " ";
    }

    private static String singularWords(String words) {
        return words.replaceAll("([a-z]{3,})s(?= )", "$1");
    }

    private static int match(String text, String term, int priority) {
        if (term.length() < 3 || (!term.contains(" ") && priority < 4
                && !java.util.Set.of("roic", "roe", "capex", "ebitda", "eps", "gdp", "inflation", "diversification").contains(term))) {
            return 0;
        }
        return text.contains(" " + term + " ") ? 10 * term.split(" ").length + priority : 0;
    }

    List<PlatformRegistry.Card> studyPlan(PlatformRegistry.Card focus, boolean beyondBasics) {
        var entries = entries();
        if (focus != null && focus.learnMetadata() != null
                && focus.route().split("/").length == 5 && !focus.route().startsWith("/learn/catalog/")) {
            var byId = new java.util.HashMap<String, Entry>();
            entries.stream().filter(entry -> entry.kind().equals("lesson"))
                    .forEach(entry -> byId.putIfAbsent(entry.card().resourceId(), entry));
            var ordered = new java.util.LinkedHashSet<PlatformRegistry.Card>();
            collectPrerequisites(byId.get(focus.resourceId()), byId, new java.util.HashSet<>(), ordered);
            return ordered.stream().skip(Math.max(0, ordered.size() - 3)).toList();
        }
        String scope;
        if (focus != null) {
            scope = focus.route().replace("/learn/catalog/", "/learn/");
        } else {
            var modules = entries.stream().filter(entry -> entry.kind().equals("module"))
                    .sorted(java.util.Comparator.comparingInt(Entry::order)).toList();
            var intro = modules.stream().filter(entry -> entry.card().detail().startsWith("Beginner")).findFirst();
            if (intro.isEmpty()) return List.of();
            var start = intro.get();
            if (beyondBasics) {
                String discipline = start.card().route().substring(0, start.card().route().lastIndexOf('/') + 1);
                var next = modules.stream().filter(entry -> entry.order() > intro.get().order()
                        && entry.card().route().startsWith(discipline)).findFirst();
                if (next.isEmpty()) return List.of();
                start = next.get();
            }
            scope = start.card().route();
        }
        final String prefix = scope + "/";
        return entries.stream().filter(entry -> entry.kind().equals("lesson")
                        && entry.card().route().startsWith(prefix))
                .sorted(java.util.Comparator.comparingInt(Entry::order)).limit(3)
                .map(Entry::card).toList();
    }

    private static void collectPrerequisites(Entry entry, java.util.Map<String, Entry> byId,
                                             java.util.Set<String> seen,
                                             java.util.LinkedHashSet<PlatformRegistry.Card> ordered) {
        if (entry == null || !seen.add(entry.card().resourceId()) || seen.size() > 32) return;
        for (String id : entry.prerequisites()) {
            collectPrerequisites(byId.get("learn:" + id), byId, seen, ordered);
        }
        ordered.add(entry.card());
    }

    private List<Entry> entries() {
        if (!enabled || !Files.isDirectory(courses)) return List.of();
        var result = new ArrayList<Entry>();
        try (var subjects = Files.list(courses)) {
            for (var subject : subjects.filter(Files::isDirectory).sorted().limit(32).toList()) {
                String subjectId = subject.getFileName().toString();
                if (!slug(subjectId)) continue;
                JsonNode subjectData = read(subject.resolve("subject.json"));
                if (!subjectId.equals(subjectData.path("id").asString()) || !visible(subjectData)) continue;
                int moduleCount = 0;
                try (var modules = Files.list(subject)) {
                    for (var module : modules.filter(Files::isDirectory).sorted().limit(64).toList()) {
                        String moduleId = module.getFileName().toString();
                        if (!slug(moduleId)) continue;
                        JsonNode manifest = read(module.resolve("module.json"));
                        if (!moduleId.equals(manifest.path("id").asString()) || !visible(manifest)) continue;
                        String route = "/learn/" + subjectId + "/" + moduleId;
                        int lessonCount = 0;
                        for (var linked : manifest.path("lessons")) {
                            String lessonSlug = linked.path("slug").asString();
                            String lessonId = linked.path("id").asString();
                            if (!slug(lessonSlug) || !slug(lessonId)) continue;
                            JsonNode lesson = read(module.resolve(lessonSlug).resolve("metadata.json"));
                            if (!lessonId.equals(lesson.path("id").asString()) || !visible(lesson)) continue;
                            String title = label(lesson.path("title").asString());
                            if (title.isBlank()) continue;
                            result.add(entry("lesson", subjectData.path("order").asInt() * 10_000
                                    + manifest.path("order").asInt() * 100 + lessonCount, lessonId, title, "Read this lesson in " +
                                    label(manifest.path("title").asString()) + ".", route + "/" + lessonSlug,
                                    label(lesson.path("level").asString()) + " · " +
                                    Math.clamp(lesson.path("estimatedMinutes").asInt(), 1, 120) + " min reading", lesson));
                            lessonCount++;
                        }
                        if (lessonCount == 0) continue;
                        String title = label(manifest.path("title").asString());
                        if (title.isBlank()) continue;
                        String objective = label(manifest.path("objectives").path(0).asString());
                        result.add(entry("module", subjectData.path("order").asInt() * 100 + manifest.path("order").asInt(), moduleId, title, objective.isBlank() ? "Explore the lessons in this module." : objective, route,
                                label(manifest.path("difficulty").asString()) + " · " + lessonCount + " lessons", manifest));
                        moduleCount++;
                    }
                }
                if (moduleCount > 0) result.add(entry("subject", subjectData.path("order").asInt(), subjectId, label(subjectData.path("title").asString()),
                        label(subjectData.path("description").asString()), "/learn/catalog/" + subjectId, moduleCount + " modules", subjectData));
            }
            return List.copyOf(result);
        } catch (IOException | tools.jackson.core.JacksonException ex) {
            log.warn("platform_learn_catalog_unavailable");
            return List.of();
        }
    }

    private JsonNode read(Path file) throws IOException {
        Path directory = file.startsWith(courses) ? courses : root.resolve("glossary");
        if (!Files.isRegularFile(file) || !file.toRealPath().startsWith(directory.toRealPath()) || !file.toRealPath().startsWith(root.toRealPath()) || Files.size(file) > 65_536) {
            return json.createObjectNode();
        }
        try (var input = Files.newInputStream(file)) {
            return json.readTree(input);
        }
    }

    private boolean visible(JsonNode node) {
        String status = node.path("status").asString();
        return "published".equals(status) || (preview && List.of("draft", "review", "approved").contains(status));
    }

    private static Entry entry(String kind, int order, String id, String title, String description, String route, String detail, JsonNode metadata) {
        return new Entry(kind, order, new PlatformRegistry.Card("learning_card", "learn:" + id, title, description,
                route, detail, null, null, null,
                new PlatformRegistry.LearnMetadata(metadata.path("status").asString(),
                        identifiers(metadata.path("topics")), identifiers(metadata.path("glossaryTerms")))),
                identifiers(metadata.path("prerequisites")));
    }

    private static List<String> identifiers(JsonNode values) {
        List<String> ids = new ArrayList<>();
        for (var value : values) {
            String id = value.asString();
            if (slug(id)) ids.add(id);
            if (ids.size() == 24) break;
        }
        return List.copyOf(ids);
    }

    private static String label(String value) {
        String plain = value.replaceAll("[\\p{Cntrl}<>]", " ").strip();
        return plain.substring(0, Math.min(plain.length(), 220));
    }

    private static boolean slug(String id) {
        return id != null && id.matches("[a-z0-9][a-z0-9-]{0,80}");
    }
}
