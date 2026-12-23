package com.quantora.backend.conversation.client;

import com.quantora.backend.config.AiServiceProperties;
import com.quantora.backend.conversation.dto.CitationMetadata;
import com.quantora.backend.conversation.dto.EvidenceMetadata;
import com.quantora.backend.research.ResearchProgress;
import com.quantora.backend.platform.PlatformRegistry;
import com.quantora.backend.platform.WorkspaceFinancials;
import com.quantora.backend.marketdata.internal.FinancialReadGrants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

@Component
public class FastApiClient implements AutoCloseable {

    private static final int MAX_FRAME_CHARS = 256_000;

    public record ContextMessage(String role, String content) {}

    public sealed interface Event permits Delta, Activity, Tool, Done, Failure, Progress, ResearchDone {}
    public record Delta(String text) implements Event {}
    public record Activity(String stage) implements Event {}
    public record Tool(String name, String status) implements Event {}
    public record Done(JsonNode citations, JsonNode evidence, List<String> learnSelection, boolean restricted, int focus, boolean local, boolean french) implements Event {}
    public record Failure(Problem problem) implements Event {}
    public record Progress(String name, JsonNode data) implements Event {}
    public record ResearchDone(String status, JsonNode citations) implements Event {}

    public enum Problem {
        AI_SERVICE_UNAVAILABLE("The AI service is temporarily unavailable", true),
        CONTEXT_BUDGET_EXCEEDED("The message exceeds the AI context limit. Shorten it and try again.", false),
        GENERATION_TIMEOUT("The response took too long to generate", true),
        UPSTREAM_ERROR("The AI service could not generate a response", true),
        INVALID_UPSTREAM_RESPONSE("The AI service returned an invalid response", true),
        PERSISTENCE_FAILED("The response could not be saved", true),
        INTERNAL_ERROR("The response could not be generated", true);

        private final String detail;
        private final boolean retryable;

        Problem(String detail, boolean retryable) {
            this.detail = detail;
            this.retryable = retryable;
        }

        public String detail() {
            return detail;
        }

        public boolean retryable() {
            return retryable;
        }
    }

    private final HttpClient http;
    private final ScheduledThreadPoolExecutor deadlines;
    private final long generationNanos;
    private final HttpRequest.Builder requestTemplate;
    private final URI researchEndpoint;
    private final ObjectMapper json;
    private final FinancialReadGrants financialGrants;
    @Value("${SAPIO_DOCUMENT_SEARCH_ENABLED:false}")
    private boolean documentSearchEnabled;
    @Value("${SAPIO_FINANCIAL_TOOLS_ENABLED:false}")
    private boolean financialToolsEnabled;

    public FastApiClient(AiServiceProperties properties, ObjectMapper json, FinancialReadGrants financialGrants,
                         @Value("${SAPIO_CHAT_SERVICE_KEY:}") String serviceKey) {
        if (!serviceKey.matches("[!-~]{32,256}")) {
            throw new IllegalStateException("Configure SAPIO_CHAT_SERVICE_KEY with 32–256 visible ASCII characters");
        }
        this.json = json;
        this.financialGrants = financialGrants;
        // Uvicorn's HTTP/1.1 server does not accept a clear-text HTTP/2 upgrade.
        this.http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout()).build();
        this.generationNanos = properties.generationTimeout().toNanos();
        this.deadlines = new ScheduledThreadPoolExecutor(1,
                Thread.ofPlatform().daemon().name("sapio-ai-deadline").factory());
        this.deadlines.setRemoveOnCancelPolicy(true);
        URI endpoint = URI.create(properties.baseUrl().toString().replaceAll("/+$", "") + "/chat/stream");
        this.researchEndpoint = URI.create(properties.baseUrl().toString().replaceAll("/+$", "") + "/internal/research/stream");
        this.requestTemplate = HttpRequest.newBuilder(endpoint)
                .header("Accept", "text/event-stream")
                .header("Content-Type", "application/json")
                .timeout(properties.generationTimeout());
        requestTemplate.header("X-Sapio-Service-Key", serviceKey);
    }

    public Stream open(List<ContextMessage> context, UUID requestId) {
        return open(context, requestId, null);
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page) {
        return open(context, requestId, page, null);
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner) {
        return open(context, requestId, page, owner, null, List.of(), List.of(), false);
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner,
                       Boolean learnAvailable, List<PlatformRegistry.Capability> capabilities,
                       List<PlatformRegistry.LearnEvidence> learnEvidence, boolean learnTools) {
        return open(context, requestId, page, owner, learnAvailable, capabilities, learnEvidence, learnTools, null);
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner,
                       Boolean learnAvailable, List<PlatformRegistry.Capability> capabilities,
                       List<PlatformRegistry.LearnEvidence> learnEvidence, boolean learnTools, WorkspaceFinancials.PublicData publicData) {
        return open(context, requestId, page, owner, learnAvailable, capabilities, learnEvidence, learnTools, publicData, List.of());
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner,
                       Boolean learnAvailable, List<PlatformRegistry.Capability> capabilities,
                       List<PlatformRegistry.LearnEvidence> learnEvidence, boolean learnTools, WorkspaceFinancials.PublicData publicData,
                       List<PlatformRegistry.Entity> entities) {
        return open(context, requestId, page, owner, learnAvailable, capabilities, learnEvidence, learnTools, publicData, entities, List.of());
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner,
                       Boolean learnAvailable, List<PlatformRegistry.Capability> capabilities,
                       List<PlatformRegistry.LearnEvidence> learnEvidence, boolean learnTools, WorkspaceFinancials.PublicData publicData,
                       List<PlatformRegistry.Entity> entities, List<java.util.Map<String, Object>> priorEvidence) {
        return open(context, requestId, page, owner, learnAvailable, capabilities, learnEvidence, learnTools, publicData,
                entities, priorEvidence, true, true, Integer.MAX_VALUE);
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner,
                       Boolean learnAvailable, List<PlatformRegistry.Capability> capabilities,
                       List<PlatformRegistry.LearnEvidence> learnEvidence, boolean learnTools, WorkspaceFinancials.PublicData publicData,
                       List<PlatformRegistry.Entity> entities, List<java.util.Map<String, Object>> priorEvidence,
                       boolean webSearchAllowed, boolean documentsAllowed) {
        return open(context, requestId, page, owner, learnAvailable, capabilities, learnEvidence, learnTools, publicData,
                entities, priorEvidence, webSearchAllowed, documentsAllowed, webSearchAllowed ? Integer.MAX_VALUE : 0);
    }

    public Stream open(List<ContextMessage> context, UUID requestId, PlatformRegistry.Page page, Long owner,
                       Boolean learnAvailable, List<PlatformRegistry.Capability> capabilities,
                       List<PlatformRegistry.LearnEvidence> learnEvidence, boolean learnTools, WorkspaceFinancials.PublicData publicData,
                       List<PlatformRegistry.Entity> entities, List<java.util.Map<String, Object>> priorEvidence,
                       boolean webSearchAllowed, boolean documentsAllowed, int webRemaining) {
        var fields = new LinkedHashMap<String, Object>();
        fields.put("messages", context);
        if (!entities.isEmpty()) fields.put("entities", entities);
        if (page != null) fields.put("platform_reference", page);
        if (learnAvailable != null) fields.put("learn_available", learnAvailable);
        if (!capabilities.isEmpty()) fields.put("platform_capabilities", capabilities);
        if (!learnEvidence.isEmpty()) fields.put("learn_evidence", learnEvidence);
        if (publicData != null) fields.put("public_financials", publicData);
        if (priorEvidence != null && !priorEvidence.isEmpty()) fields.put("prior_evidence", priorEvidence);
        String payload = json.writeValueAsString(fields);
        Long documentOwner = documentSearchEnabled && documentsAllowed ? owner : null;
        String grant = publicData != null ? null : financialGrants.issue(requestId, java.time.Duration.ofNanos(generationNanos), documentOwner, learnTools);
        var request = requestTemplate.copy().header("X-Request-ID", requestId.toString())
                .header("X-Chat-Activity", "1")
                .header("X-Sapio-Web-Search", webSearchAllowed ? "1" : "0")
                .header("X-Sapio-Web-Remaining", String.valueOf(Math.max(0, webRemaining)));
        if (grant != null && financialToolsEnabled) request.header("X-Financial-Grant", grant);
        if (grant != null && documentOwner != null) request.header("X-Document-Grant", grant);
        if (grant != null && learnTools) {
            request.header("X-Learn-Grant", grant);
            financialGrants.recordLearnResults(grant, requestId.toString(), entities.stream()
                    .map(PlatformRegistry.Entity::key).filter(id -> id.startsWith("learn:")).toList());
        }
        try {
            return new Stream(request.POST(HttpRequest.BodyPublishers.ofString(payload)).build(), grant, generationNanos, false);
        } catch (RuntimeException ex) {
            financialGrants.revoke(grant);
            throw ex;
        }
    }

    public Stream openResearch(UUID runId, UUID attemptId, Long owner, String question,
                               java.time.Instant deadline, String serviceKey) {
        return openResearch(runId, attemptId, owner, question, deadline, serviceKey, true, true, Integer.MAX_VALUE);
    }

    public Stream openResearch(UUID runId, UUID attemptId, Long owner, String question,
                               java.time.Instant deadline, String serviceKey, boolean documentsAllowed) {
        return openResearch(runId, attemptId, owner, question, deadline, serviceKey, documentsAllowed, true, Integer.MAX_VALUE);
    }

    public Stream openResearch(UUID runId, UUID attemptId, Long owner, String question,
                               java.time.Instant deadline, String serviceKey, boolean documentsAllowed,
                               boolean webSearchAllowed) {
        return openResearch(runId, attemptId, owner, question, deadline, serviceKey, documentsAllowed, webSearchAllowed,
                webSearchAllowed ? Integer.MAX_VALUE : 0);
    }

    public Stream openResearch(UUID runId, UUID attemptId, Long owner, String question,
                               java.time.Instant deadline, String serviceKey, boolean documentsAllowed,
                               boolean webSearchAllowed, int webRemaining) {
        var remaining = java.time.Duration.between(java.time.Instant.now(), deadline);
        if (remaining.isNegative() || remaining.isZero()) throw new IllegalArgumentException("Research attempt expired");
        var builder = HttpRequest.newBuilder(researchEndpoint).timeout(remaining)
                .header("Accept", "text/event-stream").header("Content-Type", "application/json")
                .header("X-Deep-Research-Key", serviceKey).header("X-Request-ID", attemptId.toString())
                .header("X-Sapio-Web-Search", webSearchAllowed ? "1" : "0")
                .header("X-Sapio-Web-Remaining", String.valueOf(Math.max(0, webRemaining)));
        Long documentOwner = documentSearchEnabled && documentsAllowed ? owner : null;
        String grant = financialGrants.issue(attemptId, remaining, documentOwner);
        if (grant != null && financialToolsEnabled) builder.header("X-Financial-Grant", grant);
        if (grant != null && documentOwner != null) builder.header("X-Document-Grant", grant);
        try {
            String payload = json.writeValueAsString(Map.of("run_id", runId.toString(), "question", question,
                                                            "deadline", deadline.toString()));
            return new Stream(builder.POST(HttpRequest.BodyPublishers.ofString(payload)).build(), grant,
                              remaining.toNanos(), true);
        } catch (RuntimeException ex) {
            financialGrants.revoke(grant);
            throw ex;
        }
    }

    @Override
    public void close() {
        deadlines.shutdownNow();
        http.close();
    }

    public final class Stream implements AutoCloseable {

        private final ArrayBlockingQueue<Event> events = new ArrayBlockingQueue<>(32);
        private final AtomicBoolean closed = new AtomicBoolean();
        private final AtomicReference<InputStream> body = new AtomicReference<>();
        private final Thread worker;
        private final String financialGrant;
        private final ScheduledFuture<?> deadline;

        private Stream(HttpRequest request, String financialGrant, long timeoutNanos, boolean research) {
            this.financialGrant = financialGrant;
            worker = Thread.ofVirtual().name("sapio-ai-upstream").start(() -> read(request, research));
            // Also stop upstream reads if the servlet thread is blocked on a slow client.
            deadline = deadlines.schedule(this::cancelRead, timeoutNanos, TimeUnit.NANOSECONDS);
        }

        public Event poll(long timeoutNanos) throws InterruptedException {
            return events.poll(timeoutNanos, TimeUnit.NANOSECONDS);
        }

        private void read(HttpRequest request, boolean research) {
            try {
                HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream input = response.body()) {
                    body.set(input);
                    if (closed.get()) {
                        return;
                    }
                    if (response.statusCode() != 200) {
                        offer(new Failure(mapStatus(response.statusCode())));
                        return;
                    }
                    String contentType = response.headers().firstValue("Content-Type").orElse("");
                    if (!contentType.split(";", 2)[0].strip().equalsIgnoreCase("text/event-stream")) {
                        offer(new Failure(Problem.INVALID_UPSTREAM_RESPONSE));
                        return;
                    }
                    parse(input, event -> {
                        if (event instanceof Done done && !done.learnSelection().isEmpty()
                                && !financialGrants.containsLearnResults(financialGrant,
                                request.headers().firstValue("X-Request-ID").orElse(null), done.learnSelection())) {
                            throw new BadStreamException();
                        }
                        offer(event);
                    }, research);
                } finally {
                    body.set(null);
                }
            } catch (HttpTimeoutException ex) {
                offer(new Failure(Problem.GENERATION_TIMEOUT));
            } catch (BadStreamException | JacksonException | CharacterCodingException ex) {
                offer(new Failure(Problem.INVALID_UPSTREAM_RESPONSE));
            } catch (IOException ex) {
                offer(new Failure(Problem.AI_SERVICE_UNAVAILABLE));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException ex) {
                offer(new Failure(Problem.INTERNAL_ERROR));
            } finally {
                financialGrants.revoke(financialGrant);
            }
        }

        private void offer(Event event) {
            if (closed.get()) {
                return;
            }
            try {
                events.put(event);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                // A cancelled reader must not enqueue a terminal event.
            }
        }

        @Override
        public void close() {
            deadline.cancel(false);
            cancelRead();
        }

        private void cancelRead() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            financialGrants.revoke(financialGrant);
            worker.interrupt();
            InputStream input = body.getAndSet(null);
            if (input != null) {
                try {
                    input.close();
                } catch (IOException ignored) {
                    // The exchange is already being cancelled.
                }
            }
        }
    }

    private void parse(InputStream input, Consumer<Event> emit, boolean research) throws IOException {
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        var reader = new BufferedReader(new InputStreamReader(input, decoder));
        String type = null;
        StringBuilder data = new StringBuilder();
        boolean hasData = false;
        int frameLength = 0;
        for (String line; (line = readLine(reader)) != null; ) {
            if (line.isEmpty()) {
                if (type != null || hasData) {
                    if (type == null || !hasData) {
                        throw new BadStreamException();
                    }
                    Event event = decode(type, data.toString(), research);
                    emit.accept(event);
                    if (!(event instanceof Delta) && !(event instanceof Progress) && !(event instanceof Activity)
                            && !(event instanceof Tool)) {
                        return;
                    }
                }
                type = null;
                data.setLength(0);
                hasData = false;
                frameLength = 0;
                continue;
            }

            frameLength += line.length() + 1;
            if (frameLength > MAX_FRAME_CHARS) {
                throw new BadStreamException();
            }
            int separator = line.indexOf(':');
            String field = separator < 0 ? line : line.substring(0, separator);
            String value = separator < 0 ? "" : line.substring(separator + 1);
            if (value.startsWith(" ")) {
                value = value.substring(1);
            }
            if (field.equals("event")) {
                type = value;
            } else if (field.equals("data")) {
                if (hasData) {
                    data.append('\n');
                }
                data.append(value);
                hasData = true;
            }
        }
        throw new BadStreamException();
    }

    private static String readLine(BufferedReader reader) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int character; (character = reader.read()) != -1; ) {
            if (character == '\n') {
                return line.toString();
            }
            if (character == '\r') {
                reader.mark(1);
                if (reader.read() != '\n') {
                    reader.reset();
                }
                return line.toString();
            }
            if (line.length() >= MAX_FRAME_CHARS) {
                throw new BadStreamException();
            }
            line.append((char) character);
        }
        return null;
    }

    private Event decode(String type, String payload, boolean research) {
        JsonNode node = json.readerFor(JsonNode.class)
                .with(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(payload);
        if (!node.isObject()) {
            throw new BadStreamException();
        }
        return switch (type) {
            case "delta" -> {
                if (!node.path("text").isString()) {
                    throw new BadStreamException();
                }
                yield new Delta(node.path("text").asString());
            }
            case "activity" -> {
                String stage = node.path("stage").asString("");
                if (research || node.size() != 1 || !java.util.Set.of(
                        "documents", "web", "financial_data", "calculation", "learning_resources", "writing").contains(stage)) {
                    throw new BadStreamException();
                }
                yield new Activity(stage);
            }
            case "tool" -> {
                if (!node.path("name").isString() || !node.path("status").isString()) {
                    throw new BadStreamException();
                }
                String name = node.path("name").asString("");
                String status = node.path("status").asString("");
                if (research || node.size() != 2 || !com.quantora.backend.conversation.dto.PublicTools.validLive(name, status)) {
                    throw new BadStreamException();
                }
                yield new Tool(name, status);
            }
            case "done" -> {
                if (research) throw new BadStreamException();
                var citations = node.path("citations");
                var evidence = node.path("evidence");
                var selected = node.path("learn_selection");
                var restricted = node.path("restricted");
                var focus = node.path("focus");
                if (!focus.isMissingNode() && (!focus.isIntegralNumber() || !focus.canConvertToInt()
                        || focus.asInt() < 1 || focus.asInt() > 12)) throw new BadStreamException();
                var french = node.path("french");
                if (!french.isMissingNode() && (focus.isMissingNode() || !french.isBoolean())) throw new BadStreamException();
                int knownFields = (french.isMissingNode() ? 0 : 1) + (focus.isMissingNode() ? 0 : 1) + (citations.isMissingNode() ? 0 : 1) + (selected.isMissingNode() ? 0 : 1)
                        + (restricted.isMissingNode() ? 0 : 1) + (evidence.isMissingNode() ? 0 : 1);
                if ((!restricted.isMissingNode() && (!restricted.isBoolean() || (restricted.asBoolean() && knownFields != 1)))
                        || node.size() != knownFields || (!citations.isMissingNode() && !CitationMetadata.valid(citations))
                        || (!evidence.isMissingNode() && !EvidenceMetadata.valid(evidence))) {
                    throw new BadStreamException();
                }
                List<String> ids = new java.util.ArrayList<>();
                if (!selected.isMissingNode()) {
                    if (!selected.isArray() || selected.isEmpty() || selected.size() > 3) throw new BadStreamException();
                    for (var item : selected) {
                        String id = item.asString("");
                        if (!item.isString() || !id.matches("learn:[a-z0-9][a-z0-9-]{0,80}") || ids.contains(id)) {
                            throw new BadStreamException();
                        }
                        ids.add(id);
                    }
                }
                yield new Done(citations.isMissingNode() || citations.isEmpty() ? null : citations,
                        evidence.isMissingNode() || evidence.isEmpty() ? null : evidence,
                        List.copyOf(ids), restricted.asBoolean(false), focus.asInt(0), !french.isMissingNode(), french.asBoolean(false));
            }
            case "research_done" -> {
                var citations = node.path("citations");
                String status = node.path("status").asString("");
                if (!research || node.size() != 3 || !node.path("version").isIntegralNumber()
                        || node.path("version").asInt() != 1 || !java.util.Set.of("completed", "partial", "abstained").contains(status)
                        || !CitationMetadata.valid(citations)) throw new BadStreamException();
                yield new ResearchDone(status, citations.isEmpty() ? null : citations);
            }
            case "plan", "task_started", "task_completed", "task_failed", "source", "verification", "progress" -> {
                if (!research || !ResearchProgress.valid(type, node)) throw new BadStreamException();
                yield new Progress(type, node);
            }
            case "error" -> {
                if (!node.path("status").isIntegralNumber() || !node.path("detail").isString()) {
                    throw new BadStreamException();
                }
                yield new Failure(mapStatus(node.path("status").asInt()));
            }
            default -> throw new BadStreamException();
        };
    }

    private static Problem mapStatus(int status) {
        return switch (status) {
            case 422 -> Problem.CONTEXT_BUDGET_EXCEEDED;
            case 503 -> Problem.AI_SERVICE_UNAVAILABLE;
            case 504 -> Problem.GENERATION_TIMEOUT;
            default -> Problem.UPSTREAM_ERROR;
        };
    }

    private static final class BadStreamException extends RuntimeException {}
}
