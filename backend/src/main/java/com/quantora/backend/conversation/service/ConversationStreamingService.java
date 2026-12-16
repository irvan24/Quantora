package com.quantora.backend.conversation.service;

import com.quantora.backend.common.exception.ApiException;
import com.quantora.backend.config.AiServiceProperties;
import com.quantora.backend.conversation.client.FastApiClient;
import com.quantora.backend.conversation.client.FastApiClient.Problem;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.dto.CitationMetadata;
import com.quantora.backend.platform.PlatformComponent;
import com.quantora.backend.platform.PlatformRegistry;
import com.quantora.backend.platform.PlatformRouter;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class ConversationStreamingService {

    private static final Logger log = LoggerFactory.getLogger(ConversationStreamingService.class);
    private static final long HEARTBEAT_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final int MAX_ANSWER_CHARS = 100_000;

    private final GenerationTransactions transactions;
    private final FastApiClient client;
    private final AiServiceProperties properties;
    private final ObjectMapper json;
    private final PlatformRegistry registry;
    private final PlatformRouter router;

    public ConversationStreamingService(GenerationTransactions transactions, FastApiClient client,
                                        AiServiceProperties properties, ObjectMapper json,
                                        PlatformRegistry registry, PlatformRouter router) {
        this.transactions = transactions;
        this.client = client;
        this.properties = properties;
        this.json = json;
        this.registry = registry;
        this.router = router;
    }

    public void stream(Long userId, SubmitMessageRequest request, HttpServletResponse response) {
        var metrics = new StreamMetrics();
        response.setHeader("X-Request-ID", metrics.id.toString());
        try {
            streamRequest(userId, request, response, metrics);
        } catch (ApiException ex) {
            metrics.outcome = "rejected";
            metrics.errorCode = "HTTP_" + ex.status().value();
            throw ex;
        } finally {
            var fields = new LinkedHashMap<String, Object>();
            fields.put("event", "ai_generation");
            fields.put("service", "spring");
            fields.put("request_id", metrics.id);
            fields.put("input_messages", metrics.inputMessages);
            fields.put("context_utf16_units", metrics.contextSize);
            fields.put("ttft_ms", metrics.firstTextMs);
            fields.put("duration_ms", elapsedMillis(metrics.started));
            fields.put("outcome", metrics.outcome);
            fields.put("routing", metrics.routing);
            fields.put("inference", metrics.inference);
            fields.put("platform_context", metrics.platformContext);
            fields.put("platform_components", metrics.components);
            fields.put("error_code", metrics.errorCode);
            log.info("{}", json.writeValueAsString(fields));
        }
    }

    private void streamRequest(Long userId, SubmitMessageRequest request, HttpServletResponse response,
                               StreamMetrics metrics) {
        GenerationTransactions.Generation generation;
        try {
            generation = transactions.begin(userId, request);
        } catch (ApiException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("Conversation submission could not be prepared");
            throw new SubmissionPreparationException();
        }

        metrics.inputMessages = generation.context().size();
        metrics.contextSize = generation.context().stream().mapToInt(message -> message.content().length()).sum();
        boolean settled = generation.attemptId() == null;
        try {
            response.setContentType("text/event-stream");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setHeader("Cache-Control", "no-store, no-transform");
            response.setHeader("X-Accel-Buffering", "no");
            event(response, "accepted", Map.of(
                    "conversationId", generation.conversationId(), "userMessageId", generation.userMessageId(),
                    "clientMessageId", generation.clientMessageId(), "title", generation.title()));
            if (generation.assistantMessageId() != null) {
                metrics.outcome = "replayed";
                event(response, "done", Map.of("conversationId", generation.conversationId(),
                        "assistantMessageId", generation.assistantMessageId(), "replayed", true));
                return;
            }

            var page = registry.validateContext(userId, request.platformContext());
            metrics.platformContext = request.platformContext() == null ? "absent" : page == null ? "unavailable" : "validated";
            var direct = router.route(request.content(), page);
            List<String> resources = direct == null ? List.of() : direct.components();
            var components = PlatformComponent.decode(String.join(",", resources));
            metrics.components = components.size();
            StreamResult result;
            if (direct == null) {
                metrics.routing = "llm";
                metrics.inference = true;
                result = relay(response, generation.context(), page, metrics, userId);
            } else {
                metrics.routing = direct.category();
                metrics.firstTextMs = elapsedMillis(metrics.started);
                event(response, "delta", Map.of("text", direct.text()));
                result = new StreamResult(direct.text(), null);
            }
            if (result.problem() != null) {
                release(generation);
                settled = true;
                metrics.failure(result.problem());
                error(response, result.problem());
                return;
            }

            UUID assistantMessageId;
            try {
                String resourceIds = components.isEmpty() ? null : String.join(",", resources);
                assistantMessageId = result.citations() != null
                        ? transactions.complete(userId, generation, result.answer(), resourceIds, result.citations().toString())
                        : resourceIds == null ? transactions.complete(userId, generation, result.answer())
                        : transactions.complete(userId, generation, result.answer(), resourceIds);
            } catch (RuntimeException ex) {
                log.warn("Assistant response could not be committed");
                release(generation);
                settled = true;
                metrics.failure(Problem.PERSISTENCE_FAILED);
                error(response, Problem.PERSISTENCE_FAILED);
                return;
            }
            settled = true;
            metrics.outcome = "completed";
            var done = new LinkedHashMap<String, Object>();
            done.put("conversationId", generation.conversationId());
            done.put("assistantMessageId", assistantMessageId);
            done.put("replayed", false);
            if (!components.isEmpty()) done.put("components", components);
            if (result.citations() != null) done.put("citations", result.citations());
            event(response, "done", done);
        } catch (IOException ignored) {
            metrics.outcome = "cancelled";
            // A write failure signals that the caller has disconnected.
        } catch (InterruptedException ex) {
            metrics.outcome = "cancelled";
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.warn("Unexpected AI stream failure");
            if (settled) {
                return;
            }
            release(generation);
            settled = true;
            try {
                metrics.failure(Problem.INTERNAL_ERROR);
                error(response, Problem.INTERNAL_ERROR);
            } catch (IOException ignored) {
                // The caller has disconnected.
            }
        } finally {
            if (!settled) {
                release(generation);
            }
        }
    }

    private void release(GenerationTransactions.Generation generation) {
        try {
            transactions.fail(generation);
        } catch (RuntimeException ex) {
            log.warn("Generation state could not be released; its lease will expire");
        }
    }

    private StreamResult relay(HttpServletResponse response, List<FastApiClient.ContextMessage> context,
                               PlatformRegistry.Page page, StreamMetrics metrics, Long userId) throws IOException, InterruptedException {
        StringBuilder answer = new StringBuilder();
        long deadline = System.nanoTime() + properties.generationTimeout().toNanos();
        try (FastApiClient.Stream stream = client.open(context, metrics.id, page, userId)) {
            while (true) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    return new StreamResult(null, Problem.GENERATION_TIMEOUT);
                }
                switch (stream.poll(Math.min(remaining, HEARTBEAT_NANOS))) {
                    case null -> {
                        if (deadline - System.nanoTime() <= 0) {
                            return new StreamResult(null, Problem.GENERATION_TIMEOUT);
                        }
                        write(response, ": keepalive\n\n");
                    }
                    case FastApiClient.Delta delta -> {
                        if (delta.text().length() > MAX_ANSWER_CHARS - answer.length() || delta.text().indexOf(0) >= 0) {
                            return new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE);
                        }
                        if (metrics.firstTextMs == null && !delta.text().isEmpty()) {
                            metrics.firstTextMs = elapsedMillis(metrics.started);
                        }
                        answer.append(delta.text());
                        event(response, "delta", Map.of("text", delta.text()));
                    }
                    case FastApiClient.Done done -> {
                        return answer.toString().isBlank() || !CitationMetadata.matchesAnswer(answer.toString(), done.citations())
                                ? new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE)
                                : new StreamResult(answer.toString(), null, done.citations());
                    }
                    case FastApiClient.Failure failure -> {
                        return new StreamResult(null, failure.problem());
                    }
                    case FastApiClient.Progress progress -> {
                        return new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE);
                    }
                    case FastApiClient.ResearchDone done -> {
                        return new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE);
                    }
                }
            }
        }
    }

    private static long elapsedMillis(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    private static final class StreamMetrics {
        private final UUID id = UUID.randomUUID();
        private final long started = System.nanoTime();
        private Integer inputMessages;
        private Integer contextSize;
        private Long firstTextMs;
        private String outcome = "cancelled";
        private String errorCode;
        private String routing;
        private boolean inference;
        private String platformContext;
        private int components;

        private void failure(Problem problem) {
            outcome = problem == Problem.GENERATION_TIMEOUT ? "timeout" : "error";
            errorCode = problem.name();
        }
    }

    private record StreamResult(String answer, Problem problem, tools.jackson.databind.JsonNode citations) {
        private StreamResult(String answer, Problem problem) {
            this(answer, problem, null);
        }
    }

    private void error(HttpServletResponse response, Problem problem) throws IOException {
        event(response, "error", Map.of("code", problem.name(), "detail", problem.detail(), "retryable", problem.retryable()));
    }

    private void event(HttpServletResponse response, String name, Map<String, ?> data) throws IOException {
        write(response, "event: " + name + "\ndata: " + json.writeValueAsString(data) + "\n\n");
    }

    private static void write(HttpServletResponse response, String frame) throws IOException {
        response.getOutputStream().write(frame.getBytes(StandardCharsets.UTF_8));
        response.flushBuffer();
    }

    private static final class SubmissionPreparationException extends ApiException {
        private SubmissionPreparationException() {
            super(HttpStatus.INTERNAL_SERVER_ERROR, "The message could not be saved");
        }
    }
}
