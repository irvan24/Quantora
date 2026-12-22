package com.quantora.backend.platform;

import com.quantora.backend.marketdata.MarketDataClient;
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

class PlatformRouterTest {
    @TempDir Path home;

    private PlatformRegistry registry(boolean preview, String profile) throws Exception {
        var env = new MockEnvironment();
        env.setActiveProfiles(profile);
        var mapper = new ObjectMapper();
        return new PlatformRegistry(mapper, new PlatformLearnCatalog(mapper, env, home.toString(), preview),
                mock(MarketDataClient.class), mock(ThesisDraftRepository.class), false);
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
                 "lessons":[{"id":"sample-001","slug":"topic"},{"id":"sample-002","slug":"later"}]}
                """);
        Files.writeString(lesson.resolve("metadata.json"), """
                {"id":"sample-001","status":"draft","title":"Compound Interest","level":"beginner",
                 "estimatedMinutes":3,"topics":["compound-interest"]}
                """);
        var later = module.resolve("later");
        Files.createDirectories(later);
        Files.writeString(later.resolve("metadata.json"), """
                {"id":"sample-002","status":"draft","title":"Time Value of Money","level":"beginner",
                 "prerequisites":["sample-001"],"topics":["present-value"]}
                """);
        var preview = registry(true, "dev");
        var publicRegistry = registry(true, "prod");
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
