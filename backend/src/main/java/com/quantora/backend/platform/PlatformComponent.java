package com.quantora.backend.platform;

import java.util.Arrays;
import java.util.List;

public record PlatformComponent(String type, String resourceId) {
    public static List<PlatformComponent> decode(String ids) {
        if (ids == null || ids.length() > 320) return List.of();
        return Arrays.stream(ids.split(",")).distinct().limit(3).map(PlatformComponent::reference)
                .filter(java.util.Objects::nonNull).toList();
    }

    private static PlatformComponent reference(String id) {
        String type;
        if ("learn".equals(id) || id.matches("learn:[a-z0-9][a-z0-9-]{0,80}")) type = "learning_card";
        else if (List.of("glossary", "research", "thesis", "sapio").contains(id)) type = "feature_card";
        else if (id.matches("company:[A-Z0-9][A-Z0-9.\\-]{0,19}")) type = "company_card";
        else if (id.matches("(?:financial-statements|valuation):[A-Z0-9][A-Z0-9.\\-]{0,19}")) type = "suggested_action";
        else return null;
        return new PlatformComponent(type, id);
    }
}
