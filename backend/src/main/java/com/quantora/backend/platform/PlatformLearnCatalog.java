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
    private final ObjectMapper json;
    private final Path root;
    private final Path courses;
    private final boolean preview;
    private final boolean enabled;

    private record Entry(String kind, int order, PlatformRegistry.Card card) {}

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

    PlatformRegistry.Card beginner() {
        var entries = entries();
        return entries.stream().filter(entry -> entry.kind().equals("module") &&
                entry.card().detail().startsWith("Beginner")).sorted(java.util.Comparator.comparingInt(Entry::order)).map(Entry::card).findFirst().orElse(null);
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
                            result.add(entry("lesson", lessonCount, lessonId, title, "Read this lesson in " +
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
                        identifiers(metadata.path("topics")), identifiers(metadata.path("glossaryTerms")))));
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
