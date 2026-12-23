package com.quantora.backend.platform;

import java.util.Arrays;
import java.util.List;

public record PlatformComponent(String type, String resourceId) {
    // Stored alongside references only. Never expose the marker as a component.
    public static final String PRIVATE_PREFIX = "account-only,";

    /** Optional account-only suffix binds a card to a particular saved record.
     * It never becomes a navigation parameter, public card or model input. */
    public static List<String> memory(String ids) {
        if (ids == null || ids.length() > 320) return List.of();
        boolean account = ids.startsWith(PRIVATE_PREFIX);
        if (account) ids = ids.substring(PRIVATE_PREFIX.length());
        return Arrays.stream(ids.split(",")).distinct().limit(3).filter(id -> {
            String[] parts = id.split("@", -1);
            if (reference(parts[0]) == null) return false;
            if (parts.length == 1) return true;
            return account && parts.length == 2 && (
                    (parts[0].equals("thesis") && parts[1].matches("[1-9][0-9]{0,17}"))
                    || (parts[0].startsWith("conversation:") && reference("conversation:" + parts[1]) != null));
        }).toList();
    }

    public static List<PlatformComponent> decode(String ids) {
        if (ids == null || ids.length() > 320) return List.of();
        if (ids.startsWith(PRIVATE_PREFIX)) return memory(ids).stream().map(id -> id.split("@", 2)[0])
                .distinct().map(PlatformComponent::reference).toList();
        return Arrays.stream(ids.split(",")).distinct().limit(3).map(PlatformComponent::reference)
                .filter(java.util.Objects::nonNull).toList();
    }

    private static PlatformComponent reference(String id) {
        String type;
        if ("learn".equals(id) || "learn-catalog".equals(id) || id.matches("learn:[a-z0-9][a-z0-9-]{0,80}")) type = "learning_card";
        else if (id.matches("conversation:[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")) type = "feature_card";
        else if (List.of("thesis-health", "glossary", "research", "thesis", "sapio", "watchlist", "portfolio", "plan", "journal", "settings").contains(id)) type = "feature_card";
        else if (id.matches("company:[A-Z0-9][A-Z0-9.\\-]{0,19}")) type = "company_card";
        else if (id.matches("(?:financial-statements|valuation|business|write-thesis):[A-Z0-9][A-Z0-9.\\-]{0,19}")) type = "suggested_action";
        else return null;
        return new PlatformComponent(type, id);
    }
}
