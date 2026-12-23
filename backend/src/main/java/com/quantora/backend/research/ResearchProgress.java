package com.quantora.backend.research;

import tools.jackson.databind.JsonNode;

import java.util.Set;

public final class ResearchProgress {
    private static final Set<String> KINDS = Set.of("financial", "document", "web", "extract");

    private ResearchProgress() {}

    public static boolean valid(String type, JsonNode node) {
        if (!node.isObject() || !node.path("version").isIntegralNumber() || node.path("version").asInt() != 1
                || !type.equals(node.path("event").asString(""))) return false;
        String run = node.path("runId").asString("");
        if (!run.matches("[a-f0-9-]{36}")) return false;
        return switch (type) {
            case "plan" -> {
                var tasks = node.path("tasks");
                if (node.size() != 4 || !tasks.isArray() || tasks.isEmpty() || tasks.size() > 6) yield false;
                boolean valid = true;
                for (var task : tasks) {
                    valid &= task.isObject() && task.size() == 3 && taskId(task) && kind(task)
                            && text(task.path("label"));
                }
                yield valid;
            }
            case "task_started" -> node.size() == 5 && taskId(node) && kind(node);
            case "task_completed", "task_failed" -> node.size() == 7 && taskId(node)
                    && Set.of("completed", "failed", "unavailable").contains(node.path("status").asString(""))
                    && number(node, "count", 12) && number(node, "durationMs", 300_000);
            case "source" -> node.size() == 5 && taskId(node) && text(node.path("title"));
            case "verification" -> node.size() == 5 && "release".equals(node.path("phase").asString(""))
                    && node.path("accepted").isBoolean()
                    || node.size() == 8 && number(node, "iteration", 3) && number(node, "covered", 6)
                    && number(node, "missing", 6) && number(node, "contradictions", 18)
                    && node.path("supplemental").isBoolean();
            case "progress" -> node.size() == 4 && "synthesis".equals(node.path("phase").asString(""));
            default -> false;
        };
    }

    private static boolean kind(JsonNode node) {
        return KINDS.contains(node.path("kind").asString(""));
    }

    private static boolean taskId(JsonNode node) {
        return node.path("taskId").asString("").matches("[0-9a-f]{24}");
    }

    private static boolean text(JsonNode node) {
        String value = node.asString("");
        return node.isString() && !value.isBlank() && value.length() <= 480 && value.indexOf('\0') < 0;
    }

    private static boolean number(JsonNode node, String key, int max) {
        var value = node.path(key);
        return value.isIntegralNumber() && value.asLong() >= 0 && value.asLong() <= max;
    }
}
