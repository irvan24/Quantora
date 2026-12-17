package com.quantora.backend.platform;

import com.quantora.backend.marketdata.FinancialReadProvider;
import com.quantora.backend.common.exception.ServiceUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.reflect.repository.ThesisDraftRepository;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class PlatformRegistry {
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z0-9][a-z0-9-]{0,80}");
    private static final Pattern SYMBOL = Pattern.compile("[A-Z0-9][A-Z0-9.\\-]{0,19}");
    private final Map<String, Feature> features;
    private final PlatformLearnCatalog catalog;
    private final FinancialReadProvider market;
    private final ThesisDraftRepository drafts;
    private final boolean companyContextEnabled;

    public record Feature(String id, String title, String description, String route, String availability, String type,
                          List<String> capabilities, List<String> limitations, List<String> requiredParameters,
                          List<String> related, String access) {}

    public record Card(String type, String resourceId, String title, String description, String route,
                       String detail, String symbol, String exchange, String sector, LearnMetadata learnMetadata) {}

    public record LearnMetadata(String status, List<String> topics, List<String> glossaryTerms) {}

    public record Context(@Size(max = 24) String section, @Size(max = 24) String resourceType,
                          @Size(max = 81) String resourceId, @Size(max = 20) String symbol, @Size(max = 24) String exchange) {}

    public record Page(String section, String symbol, String detail) {}

    public boolean learningAvailable() {
        return catalog.available();
    }

    public PlatformRegistry(ObjectMapper json, PlatformLearnCatalog catalog,
                            @Qualifier("aiFinancialReadProvider") FinancialReadProvider market,
                            ThesisDraftRepository drafts,
                            @Value("${SAPIO_FINANCIAL_TOOLS_ENABLED:false}") boolean companyContextEnabled) throws IOException {
        this.catalog = catalog;
        this.market = market;
        this.drafts = drafts;
        this.companyContextEnabled = companyContextEnabled;
        try (var input = new ClassPathResource("platform-registry.json").getInputStream()) {
            List<Feature> entries = json.readValue(input, new TypeReference<>() {});
            features = entries.stream().collect(Collectors.toUnmodifiableMap(Feature::id, Function.identity()));
        }
    }

    public Card resolve(String key) {
        if (key == null || key.length() > 123) return null;
        if (key.startsWith("learn:")) return catalog.find(key.substring(6));
        String[] parts = key.split(":", -1);
        Feature feature = features.get(parts[0]);
        if (feature == null || !feature.access().equals("authenticated") || parts.length > 2
                || !List.of("available", "preview").contains(feature.availability())) return null;
        if (key.equals("glossary") && !catalog.glossaryAvailable()) return null;

        if (feature.requiredParameters().isEmpty()) {
            return parts.length == 1 ? new Card(feature.type(), key, feature.title(), feature.description(),
                    feature.route(), feature.capabilities().getFirst(), null, null, null, null) : null;
        }
        var identity = parts.length == 2 ? identity(parts[1], null) : null;
        if (identity == null) return null;
        return new Card(feature.type(), key, feature.type().equals("company_card") ? identity.name() : feature.title(),
                feature.description(), feature.route().replace("{symbol}", identity.symbol()), null,
                identity.symbol(), identity.exchange(), identity.sector(), null);
    }

    public Card beginner() {
        return catalog.beginner();
    }

    public Page validateContext(Long userId, Context context) {
        if (context == null || context.section() == null) return null;
        String section = context.section();
        if (section.equals("learn")) {
            if (!List.of("subject", "module", "lesson").contains(String.valueOf(context.resourceType()))
                    || context.resourceId() == null || !IDENTIFIER.matcher(context.resourceId()).matches()) return null;
            var lesson = catalog.find(context.resourceId(), context.resourceType());
            return lesson == null ? null : new Page("Learn", null, lesson.title());
        }
        if (section.equals("research") && "workspace".equals(context.resourceType()) && context.symbol() == null) {
            return new Page("Research", null, null);
        }
        if (!List.of("company", "financial-statements", "valuation", "research", "thesis").contains(section)
                || !List.of("listing", "draft").contains(String.valueOf(context.resourceType()))) return null;
        String symbol = normalizeSymbol(context.symbol());
        if (symbol == null) return null;
        if (section.equals("thesis")) {
            return "draft".equals(context.resourceType()) && drafts.findByUserIdAndSymbol(userId, symbol).isPresent()
                    ? new Page("Owned thesis workspace", null, null) : null;
        }
        if (!"listing".equals(context.resourceType())) return null;
        var identity = identity(symbol, context.exchange());
        return identity == null ? null : new Page(features.get(section).title(), identity.symbol(), null);
    }

    private com.quantora.backend.marketdata.FinancialRead.Identity identity(String symbol, String exchange) {
        if (!companyContextEnabled) return null;
        symbol = normalizeSymbol(symbol);
        if (symbol == null || (exchange != null && !exchange.matches("[A-Za-z0-9 .&-]{1,24}"))) return null;
        String exact = symbol;
        try {
            var rows = market.fetchIdentity(exact).rows().stream()
                    .filter(row -> exact.equals(row.symbol()) && (exchange == null || exchange.equalsIgnoreCase(row.exchange())))
                    .filter(row -> row.name() != null && !row.name().isBlank())
                    .toList();
            return rows.size() == 1 ? rows.getFirst() : null;
        } catch (TooManyRequestsException | ServiceUnavailableException ex) {
            return null;
        }
    }

    private static String normalizeSymbol(String symbol) {
        if (symbol == null || symbol.length() > 20) return null;
        String value = symbol.toUpperCase(Locale.ROOT);
        return SYMBOL.matcher(value).matches() ? value : null;
    }
}
