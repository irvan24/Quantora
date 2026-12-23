package com.quantora.backend.conversation.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public final class PublicTools {
    public static final Set<String> NAMES = Set.of(
            "inspect_filing", "search_documents", "search_company", "get_company_profile",
            "get_financial_statements", "inspect_fiscal_years", "inspect_business",
            "search_learn", "read_learn", "show_learn_resources", "web_search", "web_extract",
            "calculate_percentage_growth", "calculate_percentage_change", "calculate_compound_growth",
            "calculate_cagr", "calculate_roi", "calculate_difference");
    public static final Set<String> LIVE_STATUSES = Set.of("running", "ok", "error");
    public static final Set<String> STORED_STATUSES = Set.of("ok", "error");
    private static final int MAX = 12;

    private PublicTools() {}

    public record Tool(String name, String status) {}

    public static boolean validLive(String name, String status) {
        return NAMES.contains(name) && LIVE_STATUSES.contains(status);
    }

    public static List<Tool> decode(String stored, ObjectMapper json) {
        if (stored == null || stored.isBlank()) return List.of();
        try {
            JsonNode node = json.readTree(stored);
            if (!node.isArray() || node.size() > MAX) return List.of();
            var tools = new ArrayList<Tool>();
            for (var item : node) {
                if (!item.path("name").isString() || !item.path("status").isString()) return List.of();
                String name = item.path("name").asString("");
                String status = item.path("status").asString("");
                if (!NAMES.contains(name) || !STORED_STATUSES.contains(status) || item.size() != 2) return List.of();
                tools.add(new Tool(name, status));
            }
            return List.copyOf(tools);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    public static String encode(List<Tool> tools, ObjectMapper json) {
        if (tools == null || tools.isEmpty()) return null;
        var stored = tools.stream()
                .filter(tool -> NAMES.contains(tool.name()) && STORED_STATUSES.contains(tool.status()))
                .limit(MAX)
                .toList();
        return stored.isEmpty() ? null : json.writeValueAsString(stored);
    }
}
