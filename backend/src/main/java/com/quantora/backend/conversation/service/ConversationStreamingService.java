package com.quantora.backend.conversation.service;

import com.quantora.backend.common.exception.ApiException;
import com.quantora.backend.config.AiServiceProperties;
import com.quantora.backend.config.PublicDemoProperties;
import com.quantora.backend.conversation.client.FastApiClient;
import com.quantora.backend.conversation.client.FastApiClient.Problem;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.dto.CitationMetadata;
import com.quantora.backend.conversation.dto.PublicTools;
import com.quantora.backend.platform.PlatformComponent;
import com.quantora.backend.platform.PlatformGuidance;
import com.quantora.backend.platform.PlatformRegistry;
import com.quantora.backend.platform.WorkspaceTools;
import com.quantora.backend.platform.WorkspaceFinancials;
import com.quantora.backend.platform.PlatformRouter;
import com.quantora.backend.usage.UsageQuotaService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayDeque;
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
    private final PlatformGuidance guidance;
    private final WorkspaceTools workspaceTools;
    private final UsageQuotaService quotas;
    private final PublicDemoProperties demo;
    @org.springframework.beans.factory.annotation.Value("${SAPIO_LEARN_TOOLS_ENABLED:false}")
    private boolean learnToolsEnabled;

    public ConversationStreamingService(GenerationTransactions transactions, FastApiClient client,
                                        AiServiceProperties properties, ObjectMapper json,
                                        PlatformRegistry registry, PlatformRouter router, PlatformGuidance guidance, WorkspaceTools workspaceTools,
                                        UsageQuotaService quotas, PublicDemoProperties demo) {
        this.workspaceTools = workspaceTools;
        this.quotas = quotas;
        this.demo = demo;
        this.guidance = guidance;
        this.transactions = transactions;
        this.client = client;
        this.properties = properties;
        this.json = json;
        this.registry = registry;
        this.router = router;
    }

    public void stream(Long userId, SubmitMessageRequest request, HttpServletResponse response, boolean activity) {
        var metrics = new StreamMetrics();
        response.setHeader("X-Request-ID", metrics.id.toString());
        try {
            streamRequest(userId, request, response, metrics, activity);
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
                               StreamMetrics metrics, boolean activity) {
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
        var observedTools = new java.util.ArrayList<PublicTools.Tool>();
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
            String previousUserText = generation.context().reversed().stream().skip(1)
                    .filter(message -> message.role().equals("user"))
                    .findFirst().map(FastApiClient.ContextMessage::content).orElse("");
            var last = "unavailable".equals(metrics.platformContext) ? GenerationTransactions.Turn.EMPTY : generation.lastTurn();
            var entities = registry.entities(request.content(), request.platformContext(), page, last.memory(), learnToolsEnabled);
            var subjects = workspaceTools.filingSubjects(request.content());
            if (!subjects.isEmpty() && !"unavailable".equals(metrics.platformContext)) {
                entities = java.util.stream.Stream.concat(subjects.stream(), entities.stream()).limit(12).toList();
            }
            var workspace = workspaceTools.prepare(userId, generation.conversationId(), request.content(), page,
                    last.question(), last.cards());
            var direct = workspace.local();
            if (direct != null && entities.stream().anyMatch(e -> e.kind().equals("lesson") || e.kind().equals("module"))
                    && WorkspaceTools.learningOnly(request.content(), page)) direct = null;
            if (direct == null && workspace.publicData() == null) {
                boolean named = entities.stream().anyMatch(PlatformRegistry.Entity::exact);
                if (!named) direct = guidance.answer(userId, request.content(), page, last.question(), last.cards(), !entities.isEmpty());
                if (direct == null && entities.isEmpty()) direct = router.route(request.content(), page, previousUserText, !learnToolsEnabled);
            }
            Boolean learnAvailable = !demo.enabled() && direct == null && (learnToolsEnabled || router.learningTopic(request.content()))
                    ? registry.learningAvailable() : null;
            List<String> resources;
            if (workspace.publicData() != null) resources = workspace.links();
            else if (direct != null && !direct.components().isEmpty()) resources = direct.components();
            else if (!learnToolsEnabled && learnAvailable != null && registry.resolve("learn") != null) resources = List.of("learn");
            else if (direct != null && !direct.category().equals("education")) resources = List.of();
            else resources = router.suggest(request.content(), previousUserText, page,
                    generation.recentResources(), !learnToolsEnabled);
            StreamResult result;
            if (direct == null) {
                metrics.routing = "llm";
                metrics.inference = true;
                // A rejected reference is distinguishable from a normal chat without a page.
                boolean unavailable = "unavailable".equals(metrics.platformContext);
                var reference = unavailable ? new PlatformRegistry.Page("Unavailable", null, null) : page;
                var learnEvidence = registry.learnEvidence(learnToolsEnabled ? List.of() : resources);
                result = relay(response, generation.context(), reference, metrics, userId, learnAvailable, learnEvidence, activity, workspace.publicData(), entities, last.evidence(), observedTools);
                if (result.focus() > 0) {
                    var selected = entities.get(result.focus() - 1);
                    if (result.answer().isBlank()) {
                        boolean fr = result.french();
                        String local = workspaceTools.reopen(userId, selected.key(), fr);
                        if (local == null || local.isBlank()) local = fr ? "Détail indisponible pour ce compte." : "Detail unavailable for this account.";
                        event(response, "delta", Map.of("text", local));
                        resources = List.of(selected.key());
                        direct = new PlatformRouter.Answer("account", local, resources);
                        result = new StreamResult(local, null, null, null, List.of(), List.of("writing"), false, 0, fr);
                    } else if (!List.of("document", "filing", "saved").contains(selected.kind())) {
                        resources = List.of(selected.key());
                    }
                }
            } else {
                metrics.routing = direct.category();
                metrics.firstTextMs = elapsedMillis(metrics.started);
                event(response, "delta", Map.of("text", direct.text()));
                result = new StreamResult(direct.text(), null, null, null, List.of(), List.of("writing"), false, 0, false);
            }
            if (result.problem() != null) {
                release(generation, observedTools);
                settled = true;
                metrics.failure(result.problem());
                error(response, result.problem());
                return;
            }

            if (result.restricted()) {
                metrics.routing = "restricted";
                metrics.inference = null; // Only FastAPI knows whether this refusal followed generation.
                resources = List.of();
            } else if (!result.learnSelection().isEmpty()) resources = registry.orderLearnSelection(result.learnSelection());
            boolean account = direct != null && direct.category().equals("account");
            if (demo.enabled()) {
                resources = resources.stream()
                        .filter(id -> id.startsWith("company:") || id.startsWith("financial-statements:")
                                || id.startsWith("valuation:") || id.startsWith("business:"))
                        .toList();
            }
            var components = PlatformComponent.decode((account ? PlatformComponent.PRIVATE_PREFIX : "") + String.join(",", resources));
            metrics.components = components.size();

            UUID assistantMessageId;
            try {
                String resourceIds = components.isEmpty() ? null : String.join(",", resources);
                if (account) {
                    resourceIds = PlatformComponent.PRIVATE_PREFIX + (resourceIds == null ? "" : resourceIds);
                }
                String citationMetadata = result.citations() == null ? null : result.citations().toString();
                String activityStages = result.activity().isEmpty() ? null : String.join(",", result.activity());
                String toolEvents = PublicTools.encode(result.tools(), json);
                assistantMessageId = transactions.complete(userId, generation, result.answer(), resourceIds,
                        citationMetadata, activityStages, result.evidence(), toolEvents);
            } catch (RuntimeException ex) {
                log.warn("Assistant response could not be committed");
                release(generation, observedTools);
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
            if (request.platformContext() != null) done.put("contextStatus", metrics.platformContext);
            if (!components.isEmpty()) done.put("components", components);
            if (result.citations() != null) done.put("citations", result.citations());
            if (result.evidenceCount() > 0) {
                done.put("evidenceCount", result.evidenceCount());
                done.put("evidenceDocuments", result.evidenceDocuments());
            }
            if (activity && !result.activity().isEmpty()) done.put("activity", result.activity());
            if (activity && !result.tools().isEmpty()) done.put("tools", result.tools());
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
            release(generation, observedTools);
            settled = true;
            try {
                metrics.failure(Problem.INTERNAL_ERROR);
                error(response, Problem.INTERNAL_ERROR);
            } catch (IOException ignored) {
                // The caller has disconnected.
            }
        } finally {
            if (!settled) {
                release(generation, observedTools);
            }
        }
    }

    private void release(GenerationTransactions.Generation generation, List<PublicTools.Tool> tools) {
        try {
            transactions.fail(generation, observedToolEvents(tools));
        } catch (RuntimeException ex) {
            log.warn("Generation state could not be released; its lease will expire");
        }
    }

    private StreamResult relay(HttpServletResponse response, List<FastApiClient.ContextMessage> context,
                               PlatformRegistry.Page page, StreamMetrics metrics, Long userId, Boolean learnAvailable,
                               List<PlatformRegistry.LearnEvidence> learnEvidence, boolean activity, WorkspaceFinancials.PublicData publicData, List<PlatformRegistry.Entity> entities,
                               List<Map<String, Object>> priorEvidence, List<PublicTools.Tool> tools)
            throws IOException, InterruptedException {
        StringBuilder answer = new StringBuilder();
        var stages = new ArrayDeque<String>();
        long deadline = System.nanoTime() + properties.generationTimeout().toNanos();
        var paid = quotas.paidTools(userId);
        try (FastApiClient.Stream stream = client.open(context, metrics.id, page, userId, learnAvailable,
                registry.publicCapabilities(paid.webSearch(), paid.documents()), learnEvidence,
                !demo.enabled() && learnToolsEnabled && Boolean.TRUE.equals(learnAvailable), publicData, entities, priorEvidence,
                paid.webSearch(), paid.documents(), paid.webRemaining())) {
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
                    case FastApiClient.Activity update -> {
                        if (recordActivity(stages, update.stage()) && activity) {
                            event(response, "activity", Map.of("stage", update.stage()));
                        }
                    }
                    case FastApiClient.Tool update -> {
                        if (recordTool(tools, update) && activity) {
                            event(response, "tool", Map.of("name", update.name(), "status", update.status()));
                        }
                    }
                    case FastApiClient.Delta delta -> {
                        if (delta.text().length() > MAX_ANSWER_CHARS - answer.length() || delta.text().indexOf(0) >= 0) {
                            return new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE);
                        }
                        if (metrics.firstTextMs == null && !delta.text().isEmpty()) {
                            metrics.firstTextMs = elapsedMillis(metrics.started);
                            recordActivity(stages, "writing");
                        }
                        answer.append(delta.text());
                        event(response, "delta", Map.of("text", delta.text()));
                    }
                    case FastApiClient.Done done -> {
                        if (done.focus() > entities.size()) return new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE);
                        if (done.local() && done.focus() > 0 && answer.isEmpty() && done.citations() == null && done.learnSelection().isEmpty()) {
                            return new StreamResult("", null, null, null, List.of(), List.of(), false, done.focus(), done.french());
                        }
                        return answer.toString().isBlank() || !CitationMetadata.matchesAnswer(answer.toString(), done.citations())
                                ? new StreamResult(null, Problem.INVALID_UPSTREAM_RESPONSE)
                                : new StreamResult(answer.toString(), null, done.citations(), done.evidence(), done.learnSelection(), List.copyOf(stages), storedTools(tools), done.restricted(), done.focus(), false);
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

    private static boolean recordActivity(ArrayDeque<String> stages, String stage) {
        if (stage.equals(stages.peekLast())) return false;
        if (stages.size() == 6) stages.removeFirst();
        stages.addLast(stage);
        return true;
    }

    private static boolean recordTool(java.util.List<PublicTools.Tool> tools, FastApiClient.Tool update) {
        if ("running".equals(update.status())) {
            if (tools.size() == 12) return false;
            tools.add(new PublicTools.Tool(update.name(), "running"));
            return true;
        }
        for (int index = tools.size() - 1; index >= 0; index--) {
            var current = tools.get(index);
            if (current.name().equals(update.name()) && "running".equals(current.status())) {
                tools.set(index, new PublicTools.Tool(update.name(), update.status()));
                return true;
            }
        }
        if (tools.size() == 12) return false;
        tools.add(new PublicTools.Tool(update.name(), update.status()));
        return true;
    }

    private static List<PublicTools.Tool> storedTools(List<PublicTools.Tool> tools) {
        return tools.stream().filter(tool -> PublicTools.STORED_STATUSES.contains(tool.status())).toList();
    }

    private String observedToolEvents(List<PublicTools.Tool> tools) {
        if (tools == null || tools.isEmpty()) {
            return null;
        }
        var observed = tools.stream()
                .filter(tool -> PublicTools.NAMES.contains(tool.name()))
                .map(tool -> Map.of("name", tool.name(), "status",
                        PublicTools.STORED_STATUSES.contains(tool.status()) ? tool.status() : "error"))
                .toList();
        return observed.isEmpty() ? null : json.writeValueAsString(observed);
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
        private Boolean inference = false;
        private String platformContext;
        private int components;

        private void failure(Problem problem) {
            outcome = problem == Problem.GENERATION_TIMEOUT ? "timeout" : "error";
            errorCode = problem.name();
        }
    }

    private record StreamResult(String answer, Problem problem, tools.jackson.databind.JsonNode citations,
                                tools.jackson.databind.JsonNode evidence, List<String> learnSelection, List<String> activity,
                                List<PublicTools.Tool> tools, boolean restricted, int focus, boolean french) {
        private StreamResult(String answer, Problem problem) {
            this(answer, problem, null, null, List.of(), List.of(), List.of(), false, 0, false);
        }

        private StreamResult(String answer, Problem problem, tools.jackson.databind.JsonNode citations,
                             tools.jackson.databind.JsonNode evidence, List<String> learnSelection, List<String> activity,
                             boolean restricted, int focus, boolean french) {
            this(answer, problem, citations, evidence, learnSelection, activity, List.of(), restricted, focus, french);
        }

        private int evidenceCount() {
            return evidence == null || !evidence.isArray() ? 0 : evidence.size();
        }

        private int evidenceDocuments() {
            if (evidence == null || !evidence.isArray()) return 0;
            var ids = new java.util.HashSet<String>();
            for (var item : evidence) {
                String key = item.path("documentIdentifier").asString("");
                ids.add(key.isBlank() ? item.path("evidenceId").asString() : key);
            }
            return ids.size();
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
