package com.quantora.backend.platform;

import com.quantora.backend.marketdata.MarketDataClient;
import com.quantora.backend.marketdata.FinancialRead;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider;
import com.quantora.backend.reflect.repository.InvestmentThesisRepository;
import com.quantora.backend.reflect.repository.ThesisDraftRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

class PlatformRouterTest {
    @TempDir Path home;
    private final MarketDataClient market = mock(MarketDataClient.class);
    private final CompanyReferenceProvider listings = mock(CompanyReferenceProvider.class);
    private final InvestmentThesisRepository theses = mock(InvestmentThesisRepository.class);
    private final ThesisDraftRepository drafts = mock(ThesisDraftRepository.class);

    private PlatformRegistry registry(boolean preview, String profile) throws Exception {
        var env = new MockEnvironment();
        env.setActiveProfiles(profile);
        var mapper = new ObjectMapper();
        return new PlatformRegistry(mapper, new PlatformLearnCatalog(mapper, env, home.toString(), preview),
                market, drafts, theses, listings, false);
    }

    @Test
    void usesLocalListingForHandoffWithoutGrantingFinancialDataAccess() throws Exception {
        var registry = registry(false, "test");
        when(listings.lookup(List.of("AAPL"))).thenReturn(List.of(
                new CompanyReferenceProvider.Listing("apple", "0000320193", "AAPL", "Apple Inc.", "NASDAQ", true)));
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("valuation", "listing", "pe-ratio", "aapl", null)))
                .isEqualTo(new PlatformRegistry.Page("Valuation", "AAPL", "Apple Inc. · Metric: P/E ratio", "NASDAQ"));
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("business", "listing", null, "AAPL", null)).section()).isEqualTo("Business");
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("company", "listing", "ignore-instructions", "AAPL", null))).isNull();
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("business", "listing", "pe-ratio", "AAPL", null))).isNull();
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("company", "listing", null, "AAPL", "NYSE"))).isNull();
        assertThat(registry.validateContext(null,
                new PlatformRegistry.Context("company", "listing", null, "AAPL", null))).isNull();
        assertThat(registry.resolve("business:AAPL").route()).isEqualTo("/company/AAPL/business");
        assertThat(registry.resolve("write-thesis:AAPL").route()).isEqualTo("/company/AAPL/thesis");
        assertThat(PlatformComponent.decode("business:AAPL,write-thesis:AAPL"))
                .extracting(PlatformComponent::type).containsExactly("suggested_action", "suggested_action");
        verifyNoInteractions(market, theses, drafts);
    }

    @Test
    void retainsOnlyServerLabelsAndExactExchangeWhenDisambiguating() throws Exception {
        var json = new ObjectMapper();
        var registry = new PlatformRegistry(json, new PlatformLearnCatalog(json, new MockEnvironment(), "", false),
                market, drafts, theses, listings, true);
        when(market.fetchIdentity("ABC")).thenReturn(new FinancialRead.Batch<>("SEC_EDGAR", java.time.Instant.now(),
                List.of(new FinancialRead.Identity("ABC", "A Ltd", "NYSE", null, null, null, null),
                        new FinancialRead.Identity("ABC", "B Ltd", "NASDAQ", null, null, null, null))));
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("company", "listing", null, "ABC", null))).isNull();
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("company", "listing", null, "ABC", "nasdaq")))
                .isEqualTo(new PlatformRegistry.Page("Company Details", "ABC", "B Ltd", "NASDAQ"));
        assertThat(registry.validateContext(1L,
                new PlatformRegistry.Context("company", "listing", null, "ABC", "NAS<DAQ"))).isNull();
        assertThat(registry.resolve("business:ABC")).isNull();
        verifyNoInteractions(listings);
    }

    @Test
    void recognizesOnlyOwnedThesesAndProvidesActualNavigation() throws Exception {
        var registry = registry(false, "test");
        var router = new PlatformRouter(registry);
        when(theses.existsByUserIdAndSymbol(1L, "AAPL")).thenReturn(true);
        when(drafts.existsByUserIdAndSymbol(2L, "AAPL")).thenReturn(true);
        when(listings.lookup(List.of("AAPL"))).thenReturn(List.of(
                new CompanyReferenceProvider.Listing("apple", "0000320193", "AAPL", "Apple Inc.", "NASDAQ", true)));
        var context = new PlatformRegistry.Context("thesis", "draft", null, "AAPL", null);
        var owned = new PlatformRegistry.Page("Owned thesis workspace", "AAPL", null);
        assertThat(registry.validateContext(1L, context)).isEqualTo(owned);
        assertThat(registry.validateContext(2L, context)).isEqualTo(owned);
        assertThat(registry.validateContext(3L, context).section()).isEqualTo("Thesis Builder");
        var answer = router.route("Comment créer une thèse d’investissement dans Sapio ?", owned);
        assertThat(answer.text()).contains("AAPL", "Save as draft", "Save thesis");
        assertThat(answer.components()).containsExactly("write-thesis:AAPL");
        assertThat(router.route("How do I create an investment thesis?", null).text()).contains("New thesis");
        assertThat(router.route("How do I create an investment thesis and write Python?", null)).isNull();
        assertThat(router.route("How can I open Business?", owned).components()).containsExactly("business:AAPL");
    }

    @Test
    void checksWorkspaceAllowlistAndPreventsMixedResourceShapes() throws Exception {
        var registry = registry(false, "test");
        assertThat(registry.validateContext(1L, new PlatformRegistry.Context("research", "workspace", "economy-us", null, null)))
                .isEqualTo(new PlatformRegistry.Page("Research", null, "US economy"));
        assertThat(registry.validateContext(1L, new PlatformRegistry.Context("research", "workspace", "private", null, null))).isNull();
        assertThat(registry.validateContext(1L, new PlatformRegistry.Context("research", "workspace", null, "AAPL", null))).isNull();
        assertThat(registry.validateContext(1L, new PlatformRegistry.Context("learn", "workspace", null, null, null)))
                .isEqualTo(new PlatformRegistry.Page("Learn", null, null));
        assertThat(registry.validateContext(1L, new PlatformRegistry.Context("learn", "workspace", "glossary", null, null))).isNull();
        for (String section : List.of("watchlist", "journal", "plan", "portfolio", "settings", "thesis", "home")) {
            assertThat(registry.validateContext(1L, new PlatformRegistry.Context(section, "workspace", null, null, null))).isNotNull();
            assertThat(registry.validateContext(1L, new PlatformRegistry.Context(section, "workspace", "42", null, null))).isNull();
        }
        assertThat(registry.publicCapabilities()).hasSizeLessThanOrEqualTo(24);
        registry.publicDemo = true;
        registry.documentSearchEnabled = true;
        assertThat(registry.publicCapabilities(true, true)).extracting(PlatformRegistry.Capability::id)
                .containsExactly("financial-analysis", "company-analysis", "web-search", "sec-filings",
                        "financial-statements", "document-search", "calculations", "financial-education", "conversation")
                .doesNotContain("learn", "research", "portfolio", "watchlist", "thesis", "plan");
        assertThat(registry.publicCapabilities(true, true))
                .filteredOn(capability -> capability.id().equals("financial-analysis") || capability.id().equals("sec-filings"))
                .allMatch(capability -> !capability.available());
        registry.publicDemo = false;
        registry.documentSearchEnabled = false;
        var enabled = new PlatformRegistry(new ObjectMapper(),
                new PlatformLearnCatalog(new ObjectMapper(), new MockEnvironment(), home.toString(), false),
                market, drafts, theses, listings, true);
        enabled.publicDemo = true;
        enabled.documentSearchEnabled = true;
        assertThat(enabled.publicCapabilities(true, true))
                .filteredOn(PlatformRegistry.Capability::available)
                .extracting(PlatformRegistry.Capability::id)
                .containsExactly("financial-analysis", "company-analysis", "web-search", "sec-filings",
                        "financial-statements", "document-search", "calculations", "financial-education", "conversation");
        assertThat(enabled.publicCapabilities(false, false))
                .filteredOn(capability -> capability.id().equals("web-search") || capability.id().equals("document-search"))
                .allMatch(capability -> !capability.available());
        assertThat(enabled.publicCapabilities()).extracting(PlatformRegistry.Capability::id)
                .doesNotContain("learn", "research", "portfolio", "watchlist", "thesis", "plan");
        enabled.publicDemo = false;
        assertThat(enabled.publicCapabilities()).extracting(PlatformRegistry.Capability::id)
                .contains("learn", "portfolio", "watchlist", "thesis");
        for (String section : List.of("watchlist", "journal", "plan", "portfolio", "settings")) {
            assertThat(registry.resolve(section).route()).isEqualTo("/" + section);
            assertThat(PlatformComponent.decode(section).getFirst().type()).isEqualTo("feature_card");
        }
        verifyNoInteractions(market, drafts, theses, listings);
    }

    @Test
    void learnToolsBypassOnlyLegacyLearningResponsesAndSuggestions() throws Exception {
        var registry = registry(true, "dev");
        var router = new PlatformRouter(registry);
        assertThat(router.route("I want to learn investing", null, "", false)).isNull();
        assertThat(router.suggest("I want to learn investing", "", null, java.util.List.of(), false)).isEmpty();
        assertThat(router.route("Can you show me Sapio courses?", null, "", false)).isNull();
        assertThat(router.route("bonjour", null, "", false).category()).isEqualTo("greeting");
    }

    @Test
    void learnGrantIsReadOnlyAndScopesReturnedCardsToItsAttempt() {
        var key = "test-service-key-for-fixture-only";
        var grants = new com.quantora.backend.marketdata.internal.FinancialReadGrants(false, key);
        var request = java.util.UUID.randomUUID();
        var token = grants.issue(request, java.time.Duration.ofSeconds(30), null, true);
        assertThat(grants.consumeLearnRead(token, request.toString(), "wrong-key")).isFalse();
        assertThat(grants.consumeLearnRead(token, "other-attempt", key)).isFalse();
        assertThat(grants.consumeLearnRead(token, request.toString(), key)).isTrue();
        assertThat(grants.consume(token, request.toString(), 1)).isFalse();
        assertThat(grants.consumeDocumentRead(token, request.toString())).isNull();
        grants.recordLearnResults(token, request.toString(), List.of("learn:sample-001"));
        assertThat(grants.containsLearnResults(token, request.toString(), List.of("learn:sample-001"))).isTrue();
        assertThat(grants.containsLearnResults(token, request.toString(), List.of("learn:sample-002"))).isFalse();
        assertThat(grants.containsLearnResults(token, "other-attempt", List.of("learn:sample-001"))).isFalse();
        grants.revoke(token);
        assertThat(grants.consumeLearnRead(token, request.toString(), key)).isFalse();
    }

    @Test
    void routesOnlyHighConfidenceRequests() throws Exception {
        var router = new PlatformRouter(registry(false, "test"));
        assertThat(router.route("Bonjour !", null).category()).isEqualTo("greeting");
        assertThat(router.route("Who are you?", null).category()).isEqualTo("identity");
        assertThat(router.route("I want to learn about investing.", null).category()).isEqualTo("education");
        assertThat(router.route("Quel ETF dois-je acheter ?", null).category()).isEqualTo("non_advisory");
        assertThat(router.route("Where can I find the glossary?", null).components()).isEmpty();
        assertThat(router.route("How can I access financial statements?", null).components()).containsExactly("research");
        assertThat(router.route("What are the risks of buying Apple shares?", null)).isNull();
        assertThat(router.route("What is a P/E ratio?", null)).isNull();
        assertThat(router.route("Should I buy Apple or calculate its growth?", null)).isNull();
        assertThat(router.route("Hello, calculate 10% of 25", null)).isNull();
    }

    @Test
    void recognizesIndirectLearningIntentWithoutTakingOverAnalysis() throws Exception {
        var router = new PlatformRouter(registry(false, "test"));
        var emptyCatalog = router.route("Vous avez des ressources pédagogiques pour comprendre la bourse ?", null);
        assertThat(emptyCatalog.category()).isEqualTo("education");
        assertThat(emptyCatalog.text()).contains("pas de liste de cours vérifiée");
        assertThat(emptyCatalog.components()).containsExactly("learn");
        for (String request : List.of("Is there somewhere here I can learn more about investing at my own pace?",
                "Et des cours pour commencer ?", "tu as des cours a me conseiller?",
                "Any courses you'd recommend?", "Do you have any courses for beginners?",
                "Sapio propose des formations ?", "Je voudrais apprendre à investir.")) {
            assertThat(router.route(request, null).category()).isEqualTo("education");
        }
        assertThat(router.route("Tu as des cours de cuisine à me conseiller ?", null)).isNull();
        assertThat(router.route("Make me a roadmap for learning async in Python", null)).isNull();
        assertThat(router.route("Where can I find my watchlist?", null).components()).containsExactly("watchlist");
        assertThat(router.route("Où trouver mes thèses ?", null).components()).containsExactly("thesis");
        assertThat(router.route("Where can I find my journal and how do I code?", null)).isNull();
        assertThat(router.route("tu sais nager?", null).category()).isEqualTo("capability");
        assertThat(router.route("Where can I learn to bake cookies here?", null)).isNull();
        assertThat(router.route("Quel est le cours de l’action Apple ?", null)).isNull();
        String mixed = "Can you explain bond funds and tell me whether there are courses in Sapio Learn?";
        assertThat(router.route(mixed, null)).isNull();
        assertThat(router.learningTopic(mixed)).isTrue();
    }

    @Test
    void keepsBeginnersOnOneConceptAndRecognizesAnUnqualifiedCatalogQuestion() throws Exception {
        var router = new PlatformRouter(registry(false, "test"));
        String newInvestor = "je suis nouveau en investissment";
        assertThat(router.route(newInvestor, null).text()).contains("gain ou une perte");
        assertThat(router.route("la bases", null, newInvestor).text()).contains("petite part d’une entreprise");
        assertThat(router.route("la bases", null, "Compare Tesla's revenue.")).isNull();
        assertThat(router.route("il y aurait des cours?", null).components()).containsExactly("learn");
        assertThat(router.route("quoi comme cours", null).text()).contains("pas de liste de cours vérifiée");
        assertThat(router.route("Quels cours de cuisine me conseiller ?", null)).isNull();
    }

    @Test
    void draftsAreVisibleOnlyInAuthorizedPreviewAndUnknownContextIsDiscarded() throws Exception {
        var subject = home.resolve("courses/foundations");
        var module = subject.resolve("sample");
        var lesson = module.resolve("topic");
        Files.createDirectories(lesson);
        Files.writeString(subject.resolve("subject.json"), """
                {"id":"foundations","status":"draft","title":"Foundations","order":1}
                """);
        Files.writeString(module.resolve("module.json"), """
                {"id":"sample","status":"draft","title":"Sample course","difficulty":"Beginner",
                 "lessons":[{"id":"sample-001","slug":"topic","metadata":"topic/metadata.json"},{"id":"sample-002","slug":"later","metadata":"later/metadata.json"}]}
                """);
        Files.writeString(lesson.resolve("metadata.json"), """
                {"id":"sample-001","slug":"topic","module":"sample","version":1,"status":"draft","title":"Compound Interest","level":"beginner",
                 "estimatedMinutes":3,"topics":["compound-interest"]}
                """);
        var later = module.resolve("later");
        Files.createDirectories(later);
        Files.writeString(later.resolve("metadata.json"), """
                {"id":"sample-002","slug":"later","module":"sample","version":1,"status":"draft","title":"Time Value of Money","level":"beginner",
                 "prerequisites":["sample-001"],"topics":["present-value"]}
                """);
        for (var path : List.of(lesson, later)) {
            Files.writeString(path.resolve("lesson.md"), "# Lesson");
            Files.writeString(path.resolve("sources.json"), "[]");
            Files.writeString(path.resolve("quiz.json"), path.equals(lesson)
                    ? "{\"lessonId\":\"sample-001\"}" : "{\"lessonId\":\"sample-002\"}");
        }
        assertThat(registry(true, "dev").learningAvailable()).isFalse();
        Files.createDirectories(home.resolve("curriculum"));
        Files.writeString(home.resolve("curriculum/beta-curriculum-manifest.json"), """
                {"units":[
                  {"id":"sample-001","slug":"topic","revision":1,"sequence":1,
                   "metadataPath":"content-studio/courses/foundations/sample/topic/metadata.json",
                   "moduleManifestPath":"content-studio/courses/foundations/sample/module.json"},
                  {"id":"sample-002","slug":"later","revision":1,"sequence":2,
                   "metadataPath":"content-studio/courses/foundations/sample/later/metadata.json",
                   "moduleManifestPath":"content-studio/courses/foundations/sample/module.json"}]}
                """);
        Files.writeString(later.resolve("quiz.json"), """
                {"lessonId":"sample-002","questions":[{"objective":"Compare dates","correctOptionId":"secret","explanation":"hidden"}]}
                """);
        var preview = registry(true, "dev");
        var publicRegistry = registry(true, "prod");
        var references = preview.entities("Time Value of Money?", null, null,
                List.of("learn:sample-001", "plan", "learn:gone"), true);
        assertThat(references).extracting(PlatformRegistry.Entity::key)
                .containsExactly("learn:sample-002", "learn:sample-001", "plan");
        assertThat(references.getFirst().exact()).isTrue();
        assertThat(preview.material("learn:sample-002").content()).isEqualTo("# Lesson");
        assertThat(preview.material("learn:sample-002").quizObjectives()).containsExactly("Compare dates");
        assertThat(preview.material("learn:sample-002").toString()).doesNotContain("secret", "hidden");
        assertThat(preview.material("learn:sample-002").prerequisites()).containsExactly("Compound Interest");
        assertThat(preview.material("learn:sample").content()).contains("Compound Interest", "Time Value of Money");
        assertThat(publicRegistry.material("learn:sample-002")).isNull();
        assertThat(preview.material("learn:../sample")).isNull();
        var key = "test-service-key-for-fixture-only";
        var grants = new com.quantora.backend.marketdata.internal.FinancialReadGrants(false, key);
        var request = java.util.UUID.randomUUID();
        var token = grants.issue(request, java.time.Duration.ofSeconds(30), null, true);
        var controller = new PlatformResourceController(preview, grants, null);
        var input = new PlatformResourceController.ReadRequest("learn:sample-002");
        assertThat(controller.read(token, request.toString(), key, input).getStatusCode().value()).isEqualTo(403);
        grants.recordLearnResults(token, request.toString(), List.of("learn:sample-002"));
        assertThat(controller.read(token, request.toString(), key, input).getBody().content()).isEqualTo("# Lesson");
        grants.revoke(token);
        assertThat(controller.read(token, request.toString(), key, input).getStatusCode().value()).isEqualTo(403);
        assertThat(new PlatformRouter(preview).route("quoi comme cours", null).components())
                .containsExactly("learn:foundations");
        var router = new PlatformRouter(preview);
        assertThat(router.suggest("J’aimerais comprendre les intérêts composés.", "", null, List.of()))
                .containsExactly("learn:sample-001");
        assertThat(router.suggest("Je ne comprends toujours pas.", "J’aimerais comprendre les intérêts composés.",
                null, List.of("learn:sample-001"))).isEmpty();
        assertThat(router.suggest("Define compound interest in one sentence.", "", null, List.of())).isEmpty();
        assertThat(router.suggest("I want to learn how to bake.", "", null, List.of())).isEmpty();
        assertThat(router.suggest("I want to organize my company research.", "", null, List.of("research"))).isEmpty();
        assertThat(router.suggest("I want to organize my company research.", "", null, List.of())).containsExactly("research");
        assertThat(router.suggest("I want to build an investment thesis.", "", null, List.of())).containsExactly("thesis");
        assertThat(new PlatformRouter(publicRegistry)
                .suggest("J’aimerais comprendre les intérêts composés.", "", null, List.of())).isEmpty();
        var plan = router.route("Make me a study plan about present value for two weeks.", null);
        assertThat(plan.components()).containsExactly("learn:sample-001", "learn:sample-002");
        assertThat(plan.text()).contains("Compound Interest", "Time Value of Money", "Week 2");
        assertThat(router.route("Quels cours proposes-tu sur l’astrophysique ?", null).components()).isEmpty();
        assertThat(router.route("Invent a course in Sapio Learn about Astro Trading.", null).components()).isEmpty();
        assertThat(new PlatformRouter(publicRegistry).route("Give me a study plan about present value.", null)
                .components()).isEmpty();
        assertThat(preview.resolve("learn:sample-001").route()).isEqualTo("/learn/foundations/sample/topic");
        assertThat(new PlatformRouter(preview).suggest("Je débute en finance", "", null, List.of()))
                .containsExactly("learn:sample");
        assertThat(new PlatformRouter(preview).route("Do you have beginner courses for learning about investing?", null)
                .components()).containsExactly("learn:sample");
        assertThat(new PlatformRouter(publicRegistry).route("Do you have beginner courses for learning about investing?", null)
                .components()).containsExactly("learn");
        assertThat(preview.searchLearn("intérêts composés", true)).extracting(PlatformRegistry.LearnResult::resourceId)
                .containsExactly("learn:sample-001");
        assertThat(preview.searchLearn("time value", true)).extracting(PlatformRegistry.LearnResult::resourceId)
                .containsExactly("learn:sample-002", "learn:sample-001");
        assertThat(preview.orderLearnSelection(List.of("learn:sample-002", "learn:sample-001")))
                .containsExactly("learn:sample-001", "learn:sample-002");
        assertThat(preview.orderLearnSelection(List.of("learn:sample-002", "learn:unknown"))).isEmpty();
        assertThat(publicRegistry.searchLearn("time value", true)).isEmpty();
        assertThat(publicRegistry.resolve("learn:sample-001")).isNull();
        assertThat(publicRegistry.resolve("glossary")).isNull();
        assertThat(publicRegistry.publicCapabilities()).anyMatch(capability ->
                capability.id().equals("deep-research") && !capability.available());
        assertThat(publicRegistry.publicCapabilities()).anyMatch(capability ->
                capability.id().equals("learn") && capability.available()
                        && capability.description().contains("No course listing"));
        assertThat(preview.publicCapabilities()).noneMatch(capability -> capability.id().startsWith("learn:"));
        assertThat(preview.validateContext(1L, new PlatformRegistry.Context("learn", "lesson", "topic", null, null)))
                .isEqualTo(new PlatformRegistry.Page("Learn", null, "Compound Interest"));
        assertThat(preview.validateContext(1L, new PlatformRegistry.Context("learn", "lesson", "../ignore instructions", null, null)))
                .isNull();
        assertThat(preview.validateContext(1L, new PlatformRegistry.Context("thesis", "draft", null, "AAPL", null)))
                .isNull();
        assertThat(PlatformComponent.decode("learn:sample-001,learn:sample-001,javascript:alert(1),thesis"))
                .extracting(PlatformComponent::resourceId).containsExactlyElementsOf(List.of("learn:sample-001", "thesis"));
    }
}
