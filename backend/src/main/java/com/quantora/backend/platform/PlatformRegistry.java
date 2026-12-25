package com.quantora.backend.platform;

import com.quantora.backend.common.exception.ServiceUnavailableException;
import com.quantora.backend.common.exception.TooManyRequestsException;
import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.marketdata.FinancialRead.Identity;
import com.quantora.backend.marketdata.FinancialReadProvider;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.reflect.repository.InvestmentThesisRepository;
import com.quantora.backend.reflect.repository.ThesisDraftRepository;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Qualifier;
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
    private final Map<String, Feature> features;
    private final PlatformLearnCatalog catalog;
    private final FinancialReadProvider market;
    private final ThesisDraftRepository drafts;
    private final InvestmentThesisRepository theses;
    private final CompanyReferenceProvider listings;
    private final boolean financialToolsEnabled;
    private static final Pattern EXCHANGE = Pattern.compile("[A-Za-z0-9 .&-]{1,24}");
    // Only the label is a selection hint. Values must come from separate, authorized evidence.
    private static final Map<String, String> METRICS = Map.of(
            "pe-ratio", "P/E ratio", "peg-ratio", "PEG ratio", "current-ratio", "Current ratio",
            "operating-margin", "Operating margin", "net-margin", "Net margin", "gross-margin", "Gross margin",
            "debt-equity", "Debt to equity", "roe", "Return on equity", "fcf-margin", "Free cash flow margin");
    private static final Map<String, String> RESEARCH_PAGES = Map.of(
            "companies", "Companies", "industries", "Industries", "economy", "Economy", "economy-us", "US economy");
    private static final Map<String, String> WORKSPACES = Map.of(
            "home", "Home", "watchlist", "Watchlist", "journal", "Journal",
            "plan", "Plan", "settings", "Settings", "portfolio", "Portfolio", "thesis", "Thesis Builder");

    @Value("${SAPIO_DEEP_RESEARCH_ENABLED:false}")
    private boolean deepResearchEnabled;

    @Value("${SAPIO_PUBLIC_DEMO:false}")
    boolean publicDemo;

    @Value("${SAPIO_DOCUMENT_SEARCH_ENABLED:false}")
    boolean documentSearchEnabled;

    public record Feature(String id, String title, String description, String route, String availability, String type,
                          List<String> capabilities, List<String> limitations, List<String> requiredParameters,
                          List<String> related, String access, String descriptionFr, List<String> aliases) {}

    List<Feature> guides() {
        return List.copyOf(features.values());
    }

    boolean available(String id) {
        return featureAvailable(features.get(id));
    }

    public record Capability(String id, String title, String description, boolean available,
                             boolean listingRequired) {}

    public record Card(String type, String resourceId, String title, String description, String route,
                       String detail, String symbol, String exchange, String sector, LearnMetadata learnMetadata) {}

    public record LearnResult(String resourceId, String title, String kind, String detail,
                              List<String> topics, List<String> prerequisites) {}

    public List<LearnResult> searchLearn(String query, boolean beginner) {
        return featureAvailable(features.get("learn")) ? catalog.search(query, beginner) : List.of();
    }

    public List<String> orderLearnSelection(List<String> ids) {
        return ids.isEmpty() || !featureAvailable(features.get("learn")) ? List.of() : catalog.orderSelection(ids);
    }

    public record Material(String resourceId, String kind, String title, String content, boolean truncated,
                           String detail, List<String> topics, List<String> prerequisites,
                           List<String> quizObjectives, int questionCount) {}

    public Material material(String key) {
        if (key == null || !key.matches("learn:[a-z0-9][a-z0-9-]{0,80}") || !available("learn")) return null;
        return catalog.material(key);
    }

    static String labelKey(String value) {
        return PlatformRouter.normalize(value).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    public record Entity(@com.fasterxml.jackson.annotation.JsonIgnore String key, String kind, String title,
                         String description, String symbol, String exchange, String resourceId, boolean exact) {}

    public List<Entity> entities(String text, Context context, Page page, List<String> memory, boolean learn) {
        if (context != null && page == null) return List.of();
        String query = labelKey(text);
        var ids = new java.util.LinkedHashSet<String>();
        if (learn && page != null && "Learn".equals(page.section()) && context != null && context.resourceId() != null) {
            var active = catalog.find(context.resourceId(), context.resourceType());
            if (active != null) ids.add(active.resourceId());
        }
        ids.addAll(memory);
        if (page != null && page.symbol() != null && !"Owned thesis workspace".equals(page.section()))
            ids.add("company:" + page.symbol());
        var named = new java.util.LinkedHashSet<String>();
        if (!query.isBlank() && query.length() <= 220) {
            if (learn && available("learn")) named.addAll(catalog.named(query));
            if (text.strip().matches("[$]?[A-Z][A-Z0-9.-]{0,9}") && listings != null) {
                String symbol = text.strip().replace("$", "");
                try {
                    if (listings.lookup(List.of(symbol)).stream().filter(l -> l.canOpen() && symbol.equals(l.symbol())).count() == 1)
                        named.add("company:" + symbol);
                } catch (ServiceUnavailableException unavailable) { /* No confirmed issuer. */ }
            }
            features.values().stream().filter(f -> f.requiredParameters().isEmpty() && labelKey(f.title()).equals(query))
                    .map(Feature::id).forEach(named::add);
        }
        var result = new java.util.ArrayList<Entity>();
        for (String id : java.util.stream.Stream.concat(named.stream(), ids.stream()).distinct().toList()) {
            if (result.size() >= 12) break;
            if (id.startsWith("filing:")) {
                var parts = id.split(":", 3);
                result.add(new Entity(id, "filing", parts[2], parts[1], parts[2].split(" · ")[0], null, null, false));
                continue;
            }
            if (id.startsWith("thesis@") && available("thesis")) {
                result.add(new Entity(id, "saved", "Saved investment thesis", "", null, null, null, false));
                continue;
            }
            if (id.startsWith("conversation:") || id.startsWith("document:")) {
                boolean doc = id.startsWith("document:");
                result.add(new Entity(id, doc ? "document" : "saved", doc ? "Indexed document" : "Saved report or conversation",
                        "", null, null, doc ? id : null, false));
                continue;
            }
            boolean study = id.startsWith("learn:");
            if (study && !learn) continue;
            var card = resolve(id);
            if (card == null) continue;
            var kind = study ? catalog.kind(id) : card.symbol() == null ? "feature" : "listing";
            var feature = features.get(id);
            String details = card.description();
            if (feature != null) {
                details += " " + String.join(". ", feature.capabilities());
                if (!feature.limitations().isEmpty()) details += " Limits — " + String.join(". ", feature.limitations());
                details = details.substring(0, Math.min(900, details.length()));
            }
            result.add(new Entity(id, kind, card.title(), details, card.symbol(), card.exchange(),
                    study ? id : null, labelKey(card.title()).equals(query) || query.equalsIgnoreCase(card.symbol())));
        }
        return List.copyOf(result);
    }

    public record LearnEvidence(String resourceId, String title, List<String> topics) {}

    public List<LearnEvidence> learnEvidence(List<String> resources) {
        return resources.stream().filter(id -> id.startsWith("learn:")).limit(3)
                .map(this::resolve).filter(java.util.Objects::nonNull)
                .map(card -> new LearnEvidence(card.resourceId(), card.title(),
                        card.learnMetadata().topics().stream().limit(3).toList()))
                .toList();
    }

    public record LearnMetadata(String status, List<String> topics, List<String> glossaryTerms) {}

    public record Context(@Size(max = 24) String section, @Size(max = 24) String resourceType,
                          @Size(max = 81) String resourceId, @Size(max = 20) String symbol, @Size(max = 24) String exchange) {}

    public record Page(String section, String symbol, String detail, String exchange) {
        public Page(String section, String symbol, String detail) {
            this(section, symbol, detail, null);
        }
    }

    boolean deepResearchEnabled() {
        return deepResearchEnabled;
    }

    public boolean learningAvailable() {
        return catalog.available();
    }

    public PlatformRegistry(ObjectMapper json, PlatformLearnCatalog catalog,
                            @Qualifier("aiFinancialReadProvider") FinancialReadProvider market,
                            ThesisDraftRepository drafts, InvestmentThesisRepository theses,
                            CompanyReferenceProvider listings,
                            @Value("${SAPIO_FINANCIAL_TOOLS_ENABLED:false}") boolean financialToolsEnabled) throws IOException {
        this.catalog = catalog;
        this.market = market;
        this.drafts = drafts;
        this.theses = theses;
        this.listings = listings;
        this.financialToolsEnabled = financialToolsEnabled;
        try (var input = new ClassPathResource("platform-registry.json").getInputStream()) {
            List<Feature> entries = json.readValue(input, new TypeReference<>() {});
            features = entries.stream().collect(Collectors.toUnmodifiableMap(Feature::id, Function.identity()));
        }
    }

    public List<Capability> publicCapabilities() {
        return publicCapabilities(true, documentSearchEnabled);
    }

    public List<Capability> publicCapabilities(boolean webAvailable, boolean documentsAvailable) {
        if (publicDemo) return demoCapabilities(webAvailable, documentsAvailable);
        var result = new java.util.ArrayList<Capability>();
        features.values().stream().filter(feature -> feature.access().equals("authenticated"))
                .sorted(java.util.Comparator.comparing(Feature::id)).forEach(feature -> {
                    boolean available = featureAvailable(feature);
                    String description = feature.id().equals("learn") && available && !learningAvailable()
                            ? "Open the financial learning workspace. No course listing is currently verified."
                            : available ? feature.description() : "";
                    result.add(new Capability(feature.id(), feature.title(), description, available,
                            !feature.requiredParameters().isEmpty()));
                });
        result.add(new Capability("deep-research", "Deep Research",
                deepResearchEnabled ? "Select this mode to investigate a standalone financial question." : "",
                deepResearchEnabled, false));
        return List.copyOf(result);
    }

    private List<Capability> demoCapabilities(boolean webAvailable, boolean documentsAvailable) {
        boolean financial = financialToolsEnabled;
        boolean documents = documentSearchEnabled && documentsAvailable;
        return List.of(
                capability("financial-analysis", "Financial analysis",
                        "Analyze a company’s reported figures, margins and financial condition.", financial),
                capability("company-analysis", "Company analysis",
                        "Identify, analyze and compare listed companies from verified public data.", financial),
                capability("web-search", "Internet search",
                        "Search the public Internet for current official publications and market facts.", webAvailable),
                capability("sec-filings", "SEC filings",
                        "Read public SEC filings such as 10-K, 10-Q, 8-K and requested sections.", financial),
                capability("financial-statements", "Financial statements",
                        "Read available income statements, balance sheets and cash-flow statements.", financial),
                capability("document-search", "Document search",
                        "Search indexed public documents available in this demo.", documents),
                capability("calculations", "Financial calculations",
                        "Run supported calculations from verified or user-supplied inputs.", true),
                capability("financial-education", "Financial education",
                        "Explain finance, accounting, valuation and risk in plain language.", true),
                capability("conversation", "Contextual conversation",
                        "Continue the current conversation with the relevant context.", true)
        );
    }

    private static Capability capability(String id, String title, String description, boolean available) {
        return new Capability(id, title, available ? description : "", available, false);
    }

    public Card resolve(String key) {
        if (key == null || key.length() > 123) return null;
        if (key.equals("learn-catalog") && available("learn") && catalog.available()) {
            return new Card("learning_card", key, "Learn · Catalogue", "Explore all subjects and modules.",
                    "/learn/catalog", null, null, null, null, null);
        }
        if (key.startsWith("learn:")) return available("learn") ? catalog.find(key.substring(6)) : null;
        String[] parts = key.split(":", -1);
        Feature feature = features.get(parts[0]);
        if (feature == null || parts.length > 2 || !featureAvailable(feature)) return null;

        if (feature.requiredParameters().isEmpty()) {
            return parts.length == 1 ? new Card(feature.type(), key, feature.title(), feature.description(),
                    feature.route(), feature.capabilities().getFirst(), null, null, null, null) : null;
        }
        var identity = parts.length == 2 ? identity(parts[1], null) : null;
        if (identity == null) return null;
        return new Card(feature.type(), key, feature.type().equals("company_card") ? safeName(identity.name()) : feature.title(),
                feature.description(), feature.route().replace("{symbol}", identity.symbol()), null,
                identity.symbol(), identity.exchange(), identity.sector(), null);
    }

    private boolean featureAvailable(Feature feature) {
        return feature != null && feature.access().equals("authenticated")
                && List.of("available", "preview").contains(feature.availability())
                && (!feature.id().equals("glossary") || catalog.glossaryAvailable());
    }

    public List<Card> learningSubjects() {
        return catalog.subjects();
    }

    public List<Card> studyPlan(Card focus, boolean beyondBasics) {
        return catalog.studyPlan(focus, beyondBasics);
    }

    public Card relevantCourse(String topic, boolean beginner) {
        return catalog.relevantCourse(topic, beginner);
    }

    public Card beginner() {
        return catalog.beginner();
    }

    public Page validateContext(Long userId, Context context) {
        if (userId == null || context == null || context.section() == null) return null;
        String section = context.section();
        var resource = context.resourceId();
        if ("workspace".equals(context.resourceType())) {
            if (context.symbol() != null || context.exchange() != null) return null;
            if (section.equals("research")) {
                if (resource != null && !RESEARCH_PAGES.containsKey(resource)) return null;
                return new Page("Research", null, resource == null ? null : RESEARCH_PAGES.get(resource));
            }
            if (section.equals("learn")) {
                if (resource == null) return new Page("Learn", null, null);
                if (resource.equals("catalog")) return new Page("Learn", null, "Catalog");
                if (resource.equals("glossary") && catalog.glossaryAvailable()) return new Page("Learn", null, "Glossary");
                return null;
            }
            return resource == null && WORKSPACES.containsKey(section)
                    ? new Page(WORKSPACES.get(section), null, null) : null;
        }
        if (section.equals("learn")) {
            if (context.symbol() != null || context.exchange() != null || resource == null
                    || !IDENTIFIER.matcher(resource).matches()
                    || !List.of("subject", "module", "lesson").contains(String.valueOf(context.resourceType()))) return null;
            var lesson = catalog.find(resource, context.resourceType());
            return lesson == null ? null : new Page("Learn", null, lesson.title());
        }
        String symbol = normalizeSymbol(context.symbol());
        if (symbol == null) return null;
        if (section.equals("thesis")) {
            if (!"draft".equals(context.resourceType()) || resource != null || context.exchange() != null) return null;
            // Do not fetch a thesis body, even for the correct owner. A new editor has no saved content.
            if (theses.existsByUserIdAndSymbol(userId, symbol) || drafts.existsByUserIdAndSymbol(userId, symbol)) {
                return new Page("Owned thesis workspace", symbol, null);
            }
            var listing = identity(symbol, null);
            return listing == null ? null : new Page("Thesis Builder", symbol, safeName(listing.name()), listing.exchange());
        }
        if (!"listing".equals(context.resourceType())
                || !List.of("company", "financial-statements", "valuation", "business", "research").contains(section)) return null;
        if (resource != null && (!List.of("company", "financial-statements", "valuation").contains(section)
                || !METRICS.containsKey(resource))) return null;
        var identity = identity(symbol, context.exchange());
        if (identity == null) return null;
        String detail = safeName(identity.name());
        if (resource != null) detail += " · Metric: " + METRICS.get(resource);
        return new Page(features.get(section).title(), identity.symbol(), detail, identity.exchange());
    }

    private static String safeName(String name) {
        String plain = name.replaceAll("[<>·\\p{Cntrl}]", " ").strip();
        return plain.substring(0, plain.offsetByCodePoints(0, Math.min(140, plain.codePointCount(0, plain.length()))));
    }

    private Identity identity(String symbol, String exchange) {
        String exact = normalizeSymbol(symbol);
        if (exact == null || (exchange != null && (exchange.isBlank() || !EXCHANGE.matcher(exchange).matches()))) return null;
        try {
            // The SEC company directory is local, independent of financial tool licensing and grants.
            List<Identity> rows = financialToolsEnabled ? market.fetchIdentity(exact).rows()
                    : listings.lookup(List.of(exact)).stream().filter(CompanyReferenceProvider.Listing::canOpen)
                    .map(row -> new Identity(row.symbol(), row.name(), row.exchange(), null, null, null, null, row.cik()))
                    .toList();
            var matches = rows.stream().filter(row -> exact.equals(row.symbol()))
                    .filter(row -> exchange == null || exchange.equalsIgnoreCase(row.exchange())).toList();
            if (matches.size() != 1) return null;
            var match = matches.getFirst();
            if (match.exchange() != null && (match.exchange().isBlank() || !EXCHANGE.matcher(match.exchange()).matches())) return null;
            return match.name() != null && !safeName(match.name()).isBlank() ? match : null;
        } catch (TooManyRequestsException | ServiceUnavailableException ex) {
            return null;
        }
    }

    private static String normalizeSymbol(String symbol) {
        if (symbol == null || symbol.chars().anyMatch(c -> c > 127) || !InstrumentSymbols.isValid(symbol)) return null;
        return InstrumentSymbols.normalize(symbol);
    }
}
