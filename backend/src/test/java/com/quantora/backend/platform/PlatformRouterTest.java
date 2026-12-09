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
                 "lessons":[{"id":"sample-001","slug":"topic"}]}
                """);
        Files.writeString(lesson.resolve("metadata.json"), """
                {"id":"sample-001","status":"draft","title":"Sample lesson","estimatedMinutes":3}
                """);
        var preview = registry(true, "dev");
        var publicRegistry = registry(true, "prod");
        assertThat(preview.resolve("learn:sample-001").route()).isEqualTo("/learn/foundations/sample/topic");
        assertThat(new PlatformRouter(preview).route("Je débute en finance", null).components())
                .containsExactly("learn:sample");
        assertThat(publicRegistry.resolve("learn:sample-001")).isNull();
        assertThat(publicRegistry.resolve("glossary")).isNull();
        assertThat(preview.validateContext(1L, new PlatformRegistry.Context("learn", "lesson", "topic", null, null)))
                .isEqualTo(new PlatformRegistry.Page("Learn", null, "Sample lesson"));
        assertThat(preview.validateContext(1L, new PlatformRegistry.Context("learn", "lesson", "../ignore instructions", null, null)))
                .isNull();
        assertThat(preview.validateContext(1L, new PlatformRegistry.Context("thesis", "draft", null, "AAPL", null)))
                .isNull();
        assertThat(PlatformComponent.decode("learn:sample-001,learn:sample-001,javascript:alert(1),thesis"))
                .extracting(PlatformComponent::resourceId).containsExactlyElementsOf(List.of("learn:sample-001", "thesis"));
    }
}
