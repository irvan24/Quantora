package com.quantora.backend.conversation;

import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.entity.SubmissionStatus;
import com.quantora.backend.conversation.repository.SubmissionRepository;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.conversation.service.GenerationTransactions;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.repository.UserRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConversationStreamingTest extends ApiTestSupport {

    private static final String FINANCIAL_KEY = "test-service-key-for-fixture-only";
    private static final String PATH = "/api/conversations/messages/stream";
    private static final AtomicReference<Upstream> BEHAVIOR = new AtomicReference<>();
    private static final AtomicReference<String> CONTEXT = new AtomicReference<>();
    private static final AtomicReference<String> UPSTREAM_REQUEST_ID = new AtomicReference<>();
    private static final AtomicInteger CALLS = new AtomicInteger();
    private static final ExecutorService UPSTREAM_WORKERS = Executors.newVirtualThreadPerTaskExecutor();
    private static final HttpServer UPSTREAM = startUpstream();
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @LocalServerPort private int port;
    @Autowired private UserRepository users;
    @Autowired private ConversationService conversations;
    @Autowired private SubmissionRepository submissions;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private GenerationTransactions transactions;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        registry.add("quantora.ai.base-url", () -> "http://127.0.0.1:" + UPSTREAM.getAddress().getPort());
        registry.add("quantora.ai.generation-timeout", () -> "4s");
        registry.add("quantora.ai.context-message-limit", () -> 4);
        registry.add("SAPIO_FINANCIAL_TOOLS_ENABLED", () -> true);
        registry.add("SAPIO_FINANCIAL_SERVICE_KEY", () -> FINANCIAL_KEY);
    }

    @BeforeEach
    void resetUpstream() {
        BEHAVIOR.set(exchange -> {
            try (OutputStream out = stream(exchange)) {
                // Use CRLF, multiple data lines and split an accent across network writes.
                byte[] bytes = ("event: delta\r\ndata: {\r\ndata: \"text\": \"Café\"}\r\n\r\n"
                        + "event: done\ndata: {}\n\n").getBytes(StandardCharsets.UTF_8);
                for (byte value : bytes) {
                    out.write(value);
                    out.flush();
                }
            }
        });
        CONTEXT.set(null);
        UPSTREAM_REQUEST_ID.set(null);
        CALLS.set(0);
    }

    @AfterAll
    static void closeUpstream() {
        UPSTREAM.stop(0);
        UPSTREAM_WORKERS.shutdownNow();
        CLIENT.close();
    }

    @Test
    void correlatesSuccessfulStreamingRequestsWithFastApi() throws Exception {
        Session owner = register(uniqueEmail("stream-correlation"));
        var response = CLIENT.send(request(owner, input(null, UUID.randomUUID(), "Question")),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("event: done");
        String requestId = response.headers().firstValue("X-Request-ID").orElseThrow();
        assertThat(UUID.fromString(requestId).toString()).isEqualTo(UPSTREAM_REQUEST_ID.get());
    }

    @Test
    void persistsPublicActivityAndStreamsItToClientsThatOptIn() throws Exception {
        Session owner = register(uniqueEmail("stream-activity"));
        BEHAVIOR.set(exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("X-Chat-Activity")).isEqualTo("1");
            try (var out = stream(exchange)) {
                write(out, "event: activity\ndata: {\"stage\":\"documents\"}\n\n"
                        + "event: delta\ndata: {\"text\":\"Café\"}\n\n"
                        + "event: done\ndata: {}\n\n");
            }
        });
        UUID key = UUID.randomUUID();
        var enabled = CLIENT.send(request(owner, input(null, key, "Question"), true),
                HttpResponse.BodyHandlers.ofString());
        assertThat(enabled.statusCode()).isEqualTo(200);
        assertThat(enabled.body()).containsSubsequence("event: accepted", "event: activity",
                "\"stage\":\"documents\"", "event: delta", "event: done", "\"activity\":[\"documents\",\"writing\"]");
        var replay = events(owner, input(null, key, "Question"));
        UUID conversation = id(replay.getFirst(), "conversationId");
        assertThat(replay.getLast().data().path("replayed").asBoolean()).isTrue();
        mockMvc.perform(get("/api/conversations/" + conversation + "/messages").with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].activity").doesNotExist())
                .andExpect(jsonPath("$.items[1].activity[0]").value("documents"))
                .andExpect(jsonPath("$.items[1].activity[1]").value("writing"));

        var legacy = CLIENT.send(request(owner, input(null, UUID.randomUUID(), "Question")),
                HttpResponse.BodyHandlers.ofString());
        assertThat(legacy.statusCode()).isEqualTo(200);
        assertThat(legacy.body()).doesNotContain("event: activity").contains("event: done");
    }

    @Test
    void financialCallbackIsAuthorizedDuringStreamAndRevokedAfterCompletion() throws Exception {
        Session owner = register(uniqueEmail("stream-financial-grant"));
        var attempt = new AtomicReference<HttpRequest.Builder>();
        var status = new AtomicInteger();
        BEHAVIOR.set(exchange -> {
            var callback = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/ai/financial/profile"))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header("X-Request-ID", exchange.getRequestHeaders().getFirst("X-Request-ID"))
                    .header("X-Financial-Service-Key", FINANCIAL_KEY)
                    .header("X-Financial-Grant", exchange.getRequestHeaders().getFirst("X-Financial-Grant"))
                    .POST(HttpRequest.BodyPublishers.ofString("{\"symbol\":\"DEMO\"}"));
            attempt.set(callback);
            status.set(CLIENT.send(callback.copy().header("X-Financial-Sequence", "1").build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            try (var out = stream(exchange)) {
                write(out, "event: delta\ndata: {\"text\":\"Fixture\"}\n\nevent: done\ndata: {}\n\n");
            }
        });
        var response = CLIENT.send(request(owner, input(null, UUID.randomUUID(), "Question")),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.body()).contains("event: done");
        assertThat(status.get()).isEqualTo(503); // The stub provider has no financial projections.
        var late = CLIENT.send(attempt.get().copy().header("X-Financial-Sequence", "2").build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(late.statusCode()).isEqualTo(403);
        assertThat(late.body()).contains("not_authorized");
    }

    @Test
    void streamsIncrementallyThenCommitsAndReplaysFirstSubmission() throws Exception {
        Session owner = register(uniqueEmail("stream-first"));
        UUID key = UUID.randomUUID();
        CountDownLatch finish = new CountDownLatch(1);
        BEHAVIOR.set(exchange -> {
            try (var out = stream(exchange)) {
                write(out, "event: delta\ndata: {\"text\":\"First \"}\n\n");
                if (finish.await(12, TimeUnit.SECONDS)) {
                    write(out, "event: delta\ndata: {\"text\":\"answer\"}\n\nevent: done\ndata: {}\n\n");
                }
            }
        });

        UUID conversationId;
        String assistantId;
        String userMessageId;
        try (var stream = open(owner, input(null, key, "  Explain   ETFs  "))) {
            Event accepted = event(stream);
            assertThat(accepted.name()).isEqualTo("accepted");
            assertThat(accepted.data().path("title").asString()).isEqualTo("Explain ETFs");
            assertThat(accepted.data().path("clientMessageId").asString()).isEqualTo(key.toString());
            conversationId = id(accepted, "conversationId");
            userMessageId = accepted.data().path("userMessageId").asString();
            assertThat(event(stream).data().path("text").asString()).isEqualTo("First ");
            assertThat(messageCount(conversationId)).isEqualTo(1);
            // FastAPI is still waiting for the latch when Spring delivers the first delta.
            finish.countDown();
            assertThat(event(stream).data().path("text").asString()).isEqualTo("answer");
            Event done = event(stream);
            assertThat(done.name()).isEqualTo("done");
            assertThat(done.data().path("replayed").asBoolean()).isFalse();
            assistantId = done.data().path("assistantMessageId").asString();
            assertThat(messageCount(conversationId)).isEqualTo(2);
            assertThat(event(stream)).isNull();
        } finally {
            finish.countDown();
        }

        List<Event> replay = events(owner, input(null, key, "  Explain   ETFs  "));
        assertThat(replay).extracting(Event::name).containsExactly("accepted", "done");
        assertThat(replay.getFirst().data().path("userMessageId").asString()).isEqualTo(userMessageId);
        assertThat(replay.getLast().data().path("assistantMessageId").asString()).isEqualTo(assistantId);
        assertThat(replay.getLast().data().path("replayed").asBoolean()).isTrue();
        assertThat(CALLS.get()).isEqualTo(1);
        assertThat(messageCount(conversationId)).isEqualTo(2);
        mockMvc.perform(get("/api/conversations/" + conversationId + "/messages").with(bearer(owner.accessToken())))
                .andExpect(jsonPath("$.items[1].content").value("First answer"));
        assertJsonError(owner, input(null, key, "Different content"), 409);
    }

    @Test
    void persistsPlatformComponentsAndReplaysWithoutCallingFastApi() throws Exception {
        Session owner = register(uniqueEmail("platform"));
        var request = input(null, UUID.randomUUID(), "What can you do?");
        var frames = events(owner, request);
        assertThat(frames).extracting(Event::name).containsExactly("accepted", "delta", "done");
        var done = frames.getLast();
        var conversation = id(done, "conversationId");
        assertThat(done.data().path("components").path(0).path("resourceId").asString()).isEqualTo("research");
        var replay = events(owner, request);
        assertThat(replay).extracting(Event::name).containsExactly("accepted", "done");
        assertThat(id(replay.getLast(), "assistantMessageId")).isEqualTo(id(done, "assistantMessageId"));
        assertThat(replay.getLast().data().path("replayed").asBoolean()).isTrue();
        assertThat(CALLS.get()).isZero();
        assertThat(messageCount(conversation)).isEqualTo(2);
        mockMvc.perform(get("/api/conversations/" + conversation + "/messages").with(bearer(owner.accessToken())))
                .andExpect(jsonPath("$.items[1].components[0].resourceId").value("research"))
                .andExpect(jsonPath("$.items[1].components[1]").doesNotExist());
    }

    @Test
    void persistsAProactiveCardWithTheGeneratedAnswerAndSuppressesItOnTheNextTurn() throws Exception {
        Session owner = register(uniqueEmail("proactive-navigation"));
        String question = "I want to organize my company research.";
        var frames = events(owner, input(null, UUID.randomUUID(), question));
        assertThat(frames).extracting(Event::name).containsExactly("accepted", "delta", "done");
        assertThat(frames.get(1).data().path("text").asString()).isEqualTo("Café");
        assertThat(frames.getLast().data().path("components").path(0).path("resourceId").asString()).isEqualTo("research");
        UUID conversation = id(frames.getLast(), "conversationId");
        mockMvc.perform(get("/api/conversations/" + conversation + "/messages").with(bearer(owner.accessToken())))
                .andExpect(jsonPath("$.items[1].components[0].resourceId").value("research"));
        var next = events(owner, input(conversation, UUID.randomUUID(), question));
        assertThat(next.getLast().data().path("components").isMissingNode()).isTrue();
        assertThat(CALLS.get()).isEqualTo(2);
        var explicit = events(owner, input(conversation, UUID.randomUUID(), "Where can I find Research?"));
        assertThat(explicit.getLast().data().path("components").path(0).path("resourceId").asString()).isEqualTo("research");
    }

    @Test
    void aCourseClaimInAssistantHistoryDoesNotBecomeCatalogueEvidence() throws Exception {
        Session owner = register(uniqueEmail("catalogue-history"));
        Long id = userId(owner);
        UUID conversation = conversations.create(id, new ConversationTitleRequest("Old roadmap")).id();
        conversations.appendUserMessage(id, conversation, "Suggest a roadmap.", null);
        conversations.appendAssistantMessage(id, conversation, "Orbital Trading is a course available in Sapio Learn.");
        var frames = events(owner, input(conversation, UUID.randomUUID(),
                "Which Sapio courses do you offer on Orbital Trading?"));
        assertThat(frames).extracting(Event::name).containsExactly("accepted", "delta", "done");
        assertThat(frames.get(1).data().path("text").asString()).contains("no matching course")
                .doesNotContain("Orbital Trading");
        assertThat(frames.getLast().data().path("components").isMissingNode()).isTrue();
        assertThat(CALLS.get()).isZero();
    }

    @Test
    void mixedLearningRequestStillUsesTheAssistantAndForwardsVerifiedAvailability() throws Exception {
        Session owner = register(uniqueEmail("mixed-learning"));
        String question = "Could you explain index funds and tell me if Sapio Learn has courses?";
        var frames = events(owner, input(null, UUID.randomUUID(), question));
        assertThat(frames).extracting(Event::name).containsExactly("accepted", "delta", "done");
        assertThat(CALLS.get()).isEqualTo(1);
        assertThat(objectMapper.readTree(CONTEXT.get()).path("learn_available").asBoolean(true)).isFalse();
        assertThat(frames.getLast().data().path("components").path(0).path("resourceId").asString()).isEqualTo("learn");
    }

    @Test
    void persistsCitationsForTheOwnerAndReplaysWithoutDuplication() throws Exception {
        Session owner = register(uniqueEmail("citations"));
        Session other = register(uniqueEmail("citations-other"));
        var request = input(null, UUID.randomUUID(), "Cite the public company filing");
        BEHAVIOR.set(exchange -> {
            try (var out = stream(exchange)) {
                write(out, "event: delta\ndata: {\"text\":\"A fact. [1](#sapio-cite-1)\"}\n\n");
                write(out, """
                        event: done
                        data: {"citations":[{"number":1,"sourceId":"sec-edgar","sourceName":"SEC EDGAR","provider":"sapios-rag","type":"indexed_document","title":"Filing","url":"https://www.sec.gov/Archives/test.htm","documentIdentifier":"%s","passages":[{"evidenceId":"doc-%s","chunkId":"%s","documentVersion":"%s","section":"Risk Factors","page":7}]}]}

                        """.formatted("a".repeat(64), "b".repeat(64), "c".repeat(64), "d".repeat(64)));
            }
        });
        var frames = events(owner, request);
        assertThat(frames).extracting(Event::name).containsExactly("accepted", "delta", "done");
        var done = frames.getLast();
        var conversation = id(done, "conversationId");
        assertThat(done.data().path("citations").path(0).path("number").asInt()).isEqualTo(1);
        var replay = events(owner, request);
        assertThat(id(replay.getLast(), "assistantMessageId")).isEqualTo(id(done, "assistantMessageId"));
        assertThat(CALLS.get()).isEqualTo(1);
        assertThat(messageCount(conversation)).isEqualTo(2);
        mockMvc.perform(get("/api/conversations/" + conversation + "/messages").with(bearer(owner.accessToken())))
                .andExpect(jsonPath("$.items[1].citations[0].sourceId").value("sec-edgar"))
                .andExpect(jsonPath("$.items[1].citations[0].passages[0].page").value(7))
                .andExpect(jsonPath("$.items[1].citations[0].passages[0].documentVersion").value("d".repeat(64)));
        mockMvc.perform(get("/api/conversations/" + conversation + "/messages").with(bearer(other.accessToken())))
                .andExpect(status().isNotFound());
        conversations.delete(userId(owner), conversation);
        assertThat(messageCount(conversation)).isZero();
    }

    @Test
    void rejectsCitationsWithUnsafeUrlsOrMissingMarkersBeforePersistence() throws Exception {
        Session owner = register(uniqueEmail("unsafe-citations"));
        for (String url : List.of("https://www.sec.gov@evil.test/", "https://www.sec.gov/test")) {
            BEHAVIOR.set(exchange -> {
                try (var out = stream(exchange)) {
                    write(out, "event: delta\ndata: {\"text\":\"Answer without a citation marker\"}\n\n");
                    write(out, """
                            event: done
                            data: {"citations":[{"number":1,"sourceId":"sec-edgar","sourceName":"SEC","provider":"parallel","type":"web_publication","title":"Filing","url":"%s"}]}

                            """.formatted(url));
                }
            });
            var frames = events(owner, input(null, UUID.randomUUID(), "Cite a public filing"));
            assertThat(frames.getLast().name()).isEqualTo("error");
            assertThat(messageCount(id(frames.getFirst(), "conversationId"))).isEqualTo(1);
        }
    }

    @Test
    void continuesOwnedConversationWithBoundedChronologicalContextAndCorrectText() throws Exception {
        Session owner = register(uniqueEmail("stream-context"));
        Long ownerId = userId(owner);
        UUID conversation = conversations.create(ownerId, new ConversationTitleRequest("Context")).id();
        conversations.appendUserMessage(ownerId, conversation, "Old question", null);
        conversations.appendAssistantMessage(ownerId, conversation, "Old answer");
        conversations.appendUserMessage(ownerId, conversation, "Recent question", null);
        conversations.appendAssistantMessage(ownerId, conversation, "Recent answer");

        UUID key = UUID.randomUUID();
        List<Event> streamed = events(owner, input(conversation, key, "Now?"));
        assertThat(streamed).extracting(Event::name).containsExactly("accepted", "delta", "done");
        assertThat(streamed.get(1).data().path("text").asString()).isEqualTo("Café");
        assertThat(id(streamed.getFirst(), "conversationId")).isEqualTo(conversation);
        var upstream = objectMapper.readTree(CONTEXT.get());
        assertThat(upstream.path("messages")).isEqualTo(objectMapper.readTree("""
                [{"role":"user","content":"Recent question"},
                {"role":"assistant","content":"Recent answer"},{"role":"user","content":"Now?"}]
                """));
        assertThat(upstream.has("platform_reference")).isFalse();
        assertThat(upstream.path("platform_capabilities").toString()).contains("Learn", "Valuation", "Thesis Builder");
        assertThat(upstream.path("platform_capabilities").toString()).doesNotContain("learn:");
        assertJsonError(owner, input(null, key, "Now?"), 409);

    }

    @Test
    void reportsOversizedContextWithoutPersistingAnAssistantMessage() throws Exception {
        Session owner = register(uniqueEmail("stream-context-limit"));
        BEHAVIOR.set(exchange -> exchange.sendResponseHeaders(422, -1));
        List<Event> streamed = events(owner, input(null, UUID.randomUUID(), "Question"));

        assertThat(streamed).extracting(Event::name).containsExactly("accepted", "error");
        assertThat(streamed.getLast().data().path("code").asString()).isEqualTo("CONTEXT_BUDGET_EXCEEDED");
        assertThat(streamed.getLast().data().path("retryable").asBoolean()).isFalse();
        assertThat(messageCount(id(streamed.getFirst(), "conversationId"))).isEqualTo(1);
    }

    @Test
    void rejectsUnauthenticatedInvalidAndForeignSubmissionsBeforeOpeningStream() throws Exception {
        Session owner = register(uniqueEmail("stream-owner"));
        Session other = register(uniqueEmail("stream-other"));
        UUID conversation = conversations.create(userId(owner), new ConversationTitleRequest("Private")).id();
        assertJsonError(null, input(conversation, UUID.randomUUID(), "Question"), 401);
        assertJsonError(other, input(conversation, UUID.randomUUID(), "Question"), 404);
        assertJsonError(owner, input(UUID.randomUUID(), UUID.randomUUID(), "Question"), 404);
        assertJsonError(owner, input(null, UUID.randomUUID(), " \t "), 400);
        assertJsonError(owner, input(null, UUID.randomUUID(), "x".repeat(8001)), 400);
        assertJsonError(owner, Map.of("content", "Missing key"), 400);
        assertThat(CALLS.get()).isZero();

        UUID key = UUID.randomUUID();
        var first = events(owner, input(null, key, "Question"));
        var second = events(other, input(null, key, "Question"));
        assertThat(id(first.getFirst(), "conversationId")).isNotEqualTo(id(second.getFirst(), "conversationId"));
    }

    @Test
    void rejectsConcurrentFirstRetryAndAnotherSendOnTheSameConversation() throws Exception {
        Session owner = register(uniqueEmail("stream-concurrency"));
        UUID key = UUID.randomUUID();
        CountDownLatch finish = new CountDownLatch(1);
        BEHAVIOR.set(exchange -> {
            try (var out = stream(exchange)) {
                if (finish.await(12, TimeUnit.SECONDS)) {
                    write(out, "event: delta\ndata: {\"text\":\"Ready\"}\n\nevent: done\ndata: {}\n\n");
                }
            }
        });

        try (var response = open(owner, input(null, key, "First"))) {
            UUID conversationId = id(event(response), "conversationId");
            assertJsonError(owner, input(null, key, "First"), 409);
            assertJsonError(owner, input(conversationId, UUID.randomUUID(), "Second"), 409);
            assertThat(messageCount(conversationId)).isEqualTo(1);
            finish.countDown();
            assertThat(event(response).name()).isEqualTo("delta");
            assertThat(event(response).name()).isEqualTo("done");
            assertThat(CALLS.get()).isEqualTo(1);
        } finally {
            finish.countDown();
        }
    }

    @Test
    void retriesFailuresAndNeverPersistsAnIncompleteAnswer() throws Exception {
        Session owner = register(uniqueEmail("stream-retry"));
        UUID key = UUID.randomUUID();
        var success = BEHAVIOR.get();
        BEHAVIOR.set(exchange -> {
            try (var out = stream(exchange)) {
                write(out, "event: delta\ndata: {\"text\":\"Partial\"}\n\n"
                        + "event: error\ndata: {\"status\":503,\"detail\":\"private upstream detail\"}\n\n");
            }
        });
        List<Event> failed = events(owner, input(null, key, "Question"));
        assertThat(failed).extracting(Event::name).containsExactly("accepted", "delta", "error");
        assertThat(failed.getLast().data().path("code").asString()).isEqualTo("AI_SERVICE_UNAVAILABLE");
        assertThat(failed.getLast().data().toString()).doesNotContain("private upstream detail");
        UUID conversation = id(failed.getFirst(), "conversationId");
        assertThat(messageCount(conversation)).isEqualTo(1);

        BEHAVIOR.set(success);
        var retried = events(owner, input(conversation, key, "Question"));
        assertThat(retried.getFirst().data()).isEqualTo(failed.getFirst().data());
        assertThat(retried.getLast().name()).isEqualTo("done");
        assertThat(messageCount(conversation)).isEqualTo(2);
    }

    @Test
    void handlesMalformedEventsAndUnexpectedEofAndHttpFailure() throws Exception {
        Session owner = register(uniqueEmail("stream-malformed"));
        for (String invalid : List.of("event: delta\ndata: {\"text\":12}\n\n",
                "event: delta\ndata: {\"text\":\"Partial\"}\n\n", "event: done\ndata: {}\n",
                "event: done\ndata: {} {}\n\n")) {
            BEHAVIOR.set(exchange -> {
                try (var out = stream(exchange)) {
                    write(out, invalid);
                }
            });
            assertFailure(owner, "INVALID_UPSTREAM_RESPONSE");
        }
        BEHAVIOR.set(exchange -> exchange.sendResponseHeaders(504, -1));
        assertFailure(owner, "GENERATION_TIMEOUT");
        BEHAVIOR.set(exchange -> exchange.sendResponseHeaders(503, -1));
        assertFailure(owner, "AI_SERVICE_UNAVAILABLE");
    }

    @Test
    void appliesDeadlineAndReleasesSubmission() throws Exception {
        Session owner = register(uniqueEmail("stream-timeout"));
        CountDownLatch release = new CountDownLatch(1);
        BEHAVIOR.set(exchange -> release.await(12, TimeUnit.SECONDS));
        try {
            assertFailure(owner, "GENERATION_TIMEOUT");
        } finally {
            release.countDown();
        }
    }

    @Test
    void cancelsUpstreamAfterBrowserDisconnectAndAllowsRetry() throws Exception {
        Session owner = register(uniqueEmail("stream-disconnect"));
        UUID key = UUID.randomUUID();
        var success = BEHAVIOR.get();
        CountDownLatch upstreamClosed = new CountDownLatch(1);
        BEHAVIOR.set(exchange -> {
            try (var out = stream(exchange)) {
                write(out, "event: delta\ndata: {\"text\":\"Partial\"}\n\n");
                for (int i = 0; i < 80; i++) {
                    Thread.sleep(100);
                    write(out, ": upstream heartbeat\n\n");
                }
            } catch (IOException ex) {
                upstreamClosed.countDown();
            }
        });
        UUID conversation;
        try (var response = open(owner, input(null, key, "Question"))) {
            conversation = id(event(response), "conversationId");
            assertThat(event(response).name()).isEqualTo("delta");
        }
        assertThat(upstreamClosed.await(3, TimeUnit.SECONDS)).isTrue();
        awaitFailed(owner, key);
        assertThat(messageCount(conversation)).isEqualTo(1);
        BEHAVIOR.set(success);
        assertThat(events(owner, input(conversation, key, "Question")).getLast().name()).isEqualTo("done");
        assertThat(messageCount(conversation)).isEqualTo(2);
    }

    @Test
    void canReclaimExpiredAttemptAndFencesOffItsCompletion() throws Exception {
        Session owner = register(uniqueEmail("stream-lease"));
        Long userId = userId(owner);
        UUID key = UUID.randomUUID();
        var first = transactions.begin(userId, new SubmitMessageRequest(null, key, "Question"));
        jdbc.update("update conversation_submissions set lease_until = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), first.submissionId());
        var retried = events(owner, input(null, key, "Question"));
        assertThat(id(retried.getFirst(), "conversationId")).isEqualTo(first.conversationId());
        assertThat(id(retried.getFirst(), "userMessageId")).isEqualTo(first.userMessageId());
        assertThatThrownBy(() -> transactions.complete(userId, first, "Stale result"))
                .isInstanceOf(ConflictException.class);
        assertThat(messageCount(first.conversationId())).isEqualTo(2);
    }

    @Test
    void neverEmitsDoneWhenAssistantPersistenceFails() throws Exception {
        Session owner = register(uniqueEmail("stream-commit"));
        doThrow(new DataIntegrityViolationException("sensitive persistence details"))
                .when(transactions).complete(eq(userId(owner)), any(), any(), any(), any(), any());
        assertFailure(owner, "PERSISTENCE_FAILED");
    }

    private void assertFailure(Session session, String code) throws Exception {
        UUID key = UUID.randomUUID();
        List<Event> frames = events(session, input(null, key, "Question"));
        assertThat(frames.getLast().name()).isEqualTo("error");
        assertThat(frames.getLast().data().path("code").asString()).isEqualTo(code);
        assertThat(frames.getLast().data().toString()).doesNotContain("sensitive persistence details");
        assertThat(frames).extracting(Event::name).doesNotContain("done");
        assertThat(messageCount(id(frames.getFirst(), "conversationId"))).isEqualTo(1);
        awaitFailed(session, key);
    }

    private void awaitFailed(Session session, UUID key) throws InterruptedException {
        Long owner = userId(session);
        for (int attempt = 0; attempt < 30; attempt++) {
            if (submissions.findByUserIdAndClientMessageId(owner, key).orElseThrow().getStatus() == SubmissionStatus.FAILED) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Submission was not released");
    }

    private long messageCount(UUID conversation) {
        return jdbc.queryForObject("select count(*) from conversation_messages where conversation_id = ?", Long.class, conversation);
    }

    private Long userId(Session session) {
        return users.findByEmailIgnoreCase(session.email()).orElseThrow().getId();
    }

    private List<Event> events(Session session, Map<String, ?> input) throws Exception {
        List<Event> frames = new ArrayList<>();
        try (var stream = open(session, input)) {
            for (Event frame; (frame = event(stream)) != null; ) {
                frames.add(frame);
            }
        }
        return frames;
    }

    private BufferedReader open(Session session, Map<String, ?> input) throws Exception {
        var response = CLIENT.send(request(session, input), HttpResponse.BodyHandlers.ofInputStream());
        InputStream body = response.body();
        if (response.statusCode() != 200) {
            try (body) {
                throw new AssertionError("Unexpected status " + response.statusCode() + ": "
                        + new String(body.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/event-stream");
        assertThat(response.headers().firstValue("X-Accel-Buffering")).contains("no");
        assertThat(response.headers().firstValue("X-Request-ID")).isPresent();
        return new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
    }

    private void assertJsonError(Session session, Map<String, ?> input, int statusCode) throws Exception {
        var response = CLIENT.send(request(session, input), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(statusCode);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/json");
        assertThat(objectMapper.readTree(response.body()).path("message").isString()).isTrue();
    }

    private HttpRequest request(Session session, Map<String, ?> input) {
        return request(session, input, false);
    }

    private HttpRequest request(Session session, Map<String, ?> input, boolean activity) {
        String suffix = activity ? "?activity=true" : "";
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + PATH + suffix))
                .header("Content-Type", "application/json").header("Accept", "text/event-stream")
                .timeout(Duration.ofSeconds(10)).POST(HttpRequest.BodyPublishers.ofString(json(input)));
        if (session != null) {
            request.header("Authorization", "Bearer " + session.accessToken());
        }
        return request.build();
    }

    private Event event(BufferedReader reader) throws IOException {
        String name = null;
        for (String line; (line = reader.readLine()) != null; ) {
            if (line.startsWith("event: ")) {
                name = line.substring(7);
            } else if (line.startsWith("data: ")) {
                return new Event(name, objectMapper.readTree(line.substring(6)));
            }
        }
        return null;
    }

    private record Event(String name, JsonNode data) {}

    private static UUID id(Event event, String field) {
        return UUID.fromString(event.data().path(field).asString());
    }

    private static Map<String, Object> input(UUID conversation, UUID key, String content) {
        Map<String, Object> input = new LinkedHashMap<>();
        if (conversation != null) {
            input.put("conversationId", conversation);
        }
        input.put("clientMessageId", key);
        input.put("content", content);
        return input;
    }

    private static HttpServer startUpstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(UPSTREAM_WORKERS);
            server.createContext("/chat/stream", exchange -> {
                try (exchange) {
                    UPSTREAM_REQUEST_ID.set(exchange.getRequestHeaders().getFirst("X-Request-ID"));
                    CALLS.incrementAndGet();
                    if (exchange.getRequestHeaders().getFirst("Upgrade") != null) {
                        exchange.sendResponseHeaders(422, -1);
                        return;
                    }
                    CONTEXT.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    BEHAVIOR.get().handle(exchange);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static OutputStream stream(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.sendResponseHeaders(200, 0);
        return exchange.getResponseBody();
    }

    private static void write(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @FunctionalInterface
    private interface Upstream {
        void handle(HttpExchange exchange) throws IOException, InterruptedException;
    }
}
