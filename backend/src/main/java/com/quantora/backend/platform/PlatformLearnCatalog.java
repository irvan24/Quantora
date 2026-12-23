package com.quantora.backend.platform;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static java.util.Map.entry;

@Component
@RequestScope
class PlatformLearnCatalog {
    private static final Logger log = LoggerFactory.getLogger(PlatformLearnCatalog.class);
    private static final java.util.Map<String, String> LEARN_TERMS = java.util.Map.ofEntries(
            entry("interets? composes?", "compound interest"),
            entry("fonds indiciels?|index funds", "index fund"),
            entry("analyse financiere|analyser (?:une|l') ?entreprise", "financial analysis"),
            entry("etats financiers", "financial statements"),
            entry("obligations?", "bonds"),
            entry("actions?", "shares"),
            entry("epargne", "saving"),
            entry("marches? financiers?", "financial markets"),
            entry("investissement", "investing"),
            entry("valorisation", "valuation"),
            entry("analyse fondamentale", "fundamental analysis"),
            entry("taux d['’ ]interet", "interest rates"),
            entry("these d['’ ]investissement", "investment thesis"),
            entry("compte de resultat", "income statement"),
            entry("bilan", "balance sheet"),
            entry("flux de tresorerie disponibles?|fcf", "free cash flow"),
            entry("dcf|actualisation des flux", "discounted cash flow"),
            entry("p/e|price earnings", "price to earnings"),
            entry("bpa", "eps"),
            entry("portefeuille", "portfolio"));
    // Re-read eligibility on the next HTTP request. A single turn can require several lookups.
    private static final int SUPPLEMENTAL = 1_000_000;
    private List<Entry> snapshot;

    List<PlatformRegistry.Card> curriculum() {
        return entries().stream().filter(e -> e.kind().equals("lesson") && e.order() < SUPPLEMENTAL)
                .sorted(java.util.Comparator.comparingInt(Entry::order)).map(Entry::card).toList();
    }

    record Chapter(String title, List<PlatformRegistry.Card> lessons) {}

    List<Chapter> chapters(List<PlatformRegistry.Card> lessons) {
        var titles = new java.util.HashMap<String, String>();
        entries().stream().filter(e -> e.kind().equals("module")).forEach(e -> titles.put(e.card().route(), e.card().title()));
        var groups = new java.util.LinkedHashMap<String, List<PlatformRegistry.Card>>();
        for (var lesson : lessons) {
            String prefix = lesson.route().substring(0, lesson.route().lastIndexOf('/'));
            groups.computeIfAbsent(prefix, k -> new ArrayList<>()).add(lesson);
        }
        return groups.entrySet().stream().map(e -> new Chapter(titles.getOrDefault(e.getKey(), "Learn"), e.getValue())).toList();
    }

    List<PlatformRegistry.Card> lessonsFor(String topic) {
        return ranked(entries(), catalogTerms(topic), false, true).stream()
                .filter(e -> e.kind().equals("lesson")).limit(3).map(Entry::card).toList();
    }

    private java.util.Map<String, JsonNode> previewRoutes() throws IOException {
        var routes = new java.util.HashMap<String, JsonNode>();
        if (preview) {
            var manifest = read(root.resolve("curriculum/beta-curriculum-manifest.json"));
            for (String group : List.of("units", "supplementalRoutes")) {
                for (var unit : manifest.path(group)) {
                    if (routes.put(unit.path("id").asString(), unit) != null) return java.util.Map.of();
                }
            }
        }
        return routes;
    }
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

    record Term(String name, String definition) {}

    List<Term> glossary(String query) {
        if (!enabled) return List.of();
        String words = searchable(catalogTerms(query));
        var results = new ArrayList<Term>();
        try {
            for (var term : read(root.resolve("glossary/terms.json")).path("terms")) {
                String status = term.path("reviewStatus").asString();
                if (!preview && !List.of("approved", "published").contains(status)) continue;
                String name = label(term.path("displayName").asString());
                if (name.length() >= 2 && words.contains(searchable(name))) {
                    results.add(new Term(name, label(term.path("definition").asString())));
                }
            }
        } catch (IOException | tools.jackson.core.JacksonException ex) {
            return List.of();
        }
        return results.stream().sorted(java.util.Comparator.comparingInt((Term t) -> t.name().length()).reversed()).limit(3).toList();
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

    List<String> named(String title) {
        return entries().stream().filter(e -> PlatformRegistry.labelKey(e.card().title()).equals(title))
                .map(e -> e.card().resourceId()).limit(3).toList();
    }

    String kind(String key) {
        return entries().stream().filter(e -> e.card().resourceId().equals(key))
                .map(Entry::kind).findFirst().orElse(null);
    }

    PlatformRegistry.Material material(String key) {
        var card = find(key.substring(6));
        if (card == null) return null;
        String kind = kind(key);
        if (!"lesson".equals(kind)) {
            var children = entries().stream().filter(e -> e.card().route().startsWith(card.route() + "/"))
                    .filter(e -> e.kind().equals("module".equals(kind) ? "lesson" : "module"))
                    .sorted(java.util.Comparator.comparingInt(Entry::order)).limit(40)
                    .map(e -> e.card().title() + " — " + e.card().description()).toList();
            return new PlatformRegistry.Material(key, kind, card.title(), card.description() + "\n" + String.join("\n", children), children.size() == 40,
                    card.detail(), card.learnMetadata().topics(), List.of(), List.of(), 0);
        }
        // Path derived only from a currently eligible, unique manifest entry.
        var file = courses.resolve(card.route().substring("/learn/".length())).resolve("lesson.md").normalize();
        try {
            if (!file.startsWith(courses) || !safeFile(file)) return null;
            JsonNode quiz = read(file.resolveSibling("quiz.json"));
            if (!key.equals("learn:" + quiz.path("lessonId").asString(""))) return null;
            var objectives = new java.util.LinkedHashSet<String>();
            for (var item : quiz.path("questions")) {
                String goal = label(item.path("objective").asString(""));
                if (!goal.isBlank()) objectives.add(goal);
                if (objectives.size() == 12) break;
            }
            var required = entries().stream().filter(e -> e.card().resourceId().equals(key))
                    .flatMap(e -> e.prerequisites().stream()).map(this::find).filter(java.util.Objects::nonNull)
                    .map(PlatformRegistry.Card::title).limit(8).toList();
            String content = Files.readString(file).strip();
            if (content.isEmpty()) return null;
            return new PlatformRegistry.Material(key, kind, card.title(),
                    content.substring(0, Math.min(12000, content.length())), content.length() > 12000, card.detail(),
                    card.learnMetadata().topics(), required, List.copyOf(objectives), quiz.path("questions").size());
        } catch (IOException ex) { return null; }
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
        // Fall back to the body for concepts absent from title and metadata. No quiz files are searched.
        if (results.isEmpty() && query.length() >= 3) {
            String phrase = searchable(query).strip();
            if (phrase.length() >= 3) {
                for (var entry : entries.stream().filter(e -> e.kind().equals("lesson")).limit(80).toList()) {
                    var item = material(entry.card().resourceId());
                    if (item != null && searchable(item.content()).contains(" " + phrase + " ")) results.add(entry.card());
                    if (results.size() >= 5) break;
                }
            }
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
                && !java.util.Set.of("roic", "roe", "capex", "ebitda", "eps", "gdp", "shares", "bonds", "saving", "etf", "etfs", "inflation", "diversification").contains(term))) {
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
        if (snapshot == null) snapshot = load();
        return snapshot;
    }

    private List<Entry> load() {
        if (!enabled || !Files.isDirectory(courses)) return List.of();
        var result = new ArrayList<Entry>();
        try (var subjects = Files.list(courses)) {
            var approved = previewRoutes();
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
                            var unit = approved.get(lessonId);
                            String base = "content-studio/courses/" + subjectId + "/" + moduleId + "/";
                            var directory = module.resolve(lessonSlug);
                            if (!(lessonSlug + "/metadata.json").equals(linked.path("metadata").asString())) continue;
                            if (preview && (unit == null || !lessonSlug.equals(unit.path("slug").asString())
                                    || !(base + "module.json").equals(unit.path("moduleManifestPath").asString())
                                    || !(base + lessonSlug + "/metadata.json").equals(unit.path("metadataPath").asString()))) continue;
                            JsonNode lesson = read(directory.resolve("metadata.json"));
                            if (unit != null && unit.has("revision")
                                    && unit.path("revision").asInt() != lesson.path("version").asInt(-1)) continue;
                            if (!safeFile(directory.resolve("lesson.md")) || !safeFile(directory.resolve("sources.json"))
                                    || !lessonId.equals(read(directory.resolve("quiz.json")).path("lessonId").asString())) continue;
                            if (!lessonId.equals(lesson.path("id").asString()) || !visible(lesson)
                                    || !lessonSlug.equals(lesson.path("slug").asString())
                                    || !moduleId.equals(lesson.path("module").asString())) continue;
                            String title = label(lesson.path("title").asString());
                            if (title.isBlank()) continue;
                            int order = preview ? unit.path("sequence").asInt(SUPPLEMENTAL)
                                    : subjectData.path("order").asInt() * 10_000 + manifest.path("order").asInt() * 100 + lessonCount;
                            result.add(catalogEntry("lesson", order, lessonId, title, "Read this lesson in " +
                                    label(manifest.path("title").asString()) + ".", route + "/" + lessonSlug,
                                    label(lesson.path("level").asString()) + " · " +
                                    Math.clamp(lesson.path("estimatedMinutes").asInt(), 1, 120) + " min reading", lesson));
                            if (order < SUPPLEMENTAL) lessonCount++;
                        }
                        if (lessonCount == 0) continue;
                        String title = label(manifest.path("title").asString());
                        if (title.isBlank()) continue;
                        String objective = label(manifest.path("objectives").path(0).asString());
                        result.add(catalogEntry("module", subjectData.path("order").asInt() * 100 + manifest.path("order").asInt(), moduleId, title, objective.isBlank() ? "Explore the lessons in this module." : objective, route,
                                label(manifest.path("difficulty").asString("Beginner")) + " · " + lessonCount + " lessons", manifest));
                        moduleCount++;
                    }
                }
                if (moduleCount > 0) result.add(catalogEntry("subject", subjectData.path("order").asInt(), subjectId, label(subjectData.path("title").asString()),
                        label(subjectData.path("description").asString()), "/learn/catalog/" + subjectId, moduleCount + " modules", subjectData));
            }
            // Ambiguous resource IDs cannot be resolved by /api/platform/resource.
            var seen = new java.util.HashSet<String>();
            var duplicate = new java.util.HashSet<String>();
            for (var entry : result) {
                if (!seen.add(entry.card().resourceId())) duplicate.add(entry.card().resourceId());
            }
            return result.stream().filter(entry -> !duplicate.contains(entry.card().resourceId())).toList();
        } catch (IOException | tools.jackson.core.JacksonException ex) {
            log.warn("platform_learn_catalog_unavailable");
            return List.of();
        }
    }

    private boolean safeFile(Path file) throws IOException {
        Path directory = file.startsWith(courses) ? courses :
                file.startsWith(root.resolve("curriculum")) ? root.resolve("curriculum") : root.resolve("glossary");
        return Files.isRegularFile(file) && file.toRealPath().startsWith(directory.toRealPath())
                && file.toRealPath().startsWith(root.toRealPath()) && Files.size(file) <= 262_144;
    }

    private JsonNode read(Path file) throws IOException {
        if (!safeFile(file)) {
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

    private static Entry catalogEntry(String kind, int order, String id, String title, String description, String route, String detail, JsonNode metadata) {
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
