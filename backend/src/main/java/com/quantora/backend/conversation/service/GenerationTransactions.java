package com.quantora.backend.conversation.service;

import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.config.AiServiceProperties;
import com.quantora.backend.conversation.client.FastApiClient.ContextMessage;
import com.quantora.backend.platform.PlatformComponent;
import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.dto.SubmitMessageRequest;
import com.quantora.backend.conversation.entity.Conversation;
import com.quantora.backend.conversation.entity.ConversationSubmission;
import com.quantora.backend.conversation.entity.Message;
import com.quantora.backend.conversation.entity.MessageRole;
import com.quantora.backend.conversation.entity.SubmissionStatus;
import com.quantora.backend.conversation.repository.ConversationRepository;
import com.quantora.backend.conversation.repository.MessageRepository;
import com.quantora.backend.conversation.repository.SubmissionRepository;
import com.quantora.backend.usage.UsageQuotaService;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class GenerationTransactions {

    private static final tools.jackson.databind.ObjectMapper CITATIONS = new tools.jackson.databind.ObjectMapper();
    private final ActiveUsers users;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final SubmissionRepository submissions;
    private final ConversationService conversationService;
    private final ConversationEvidenceService evidenceWriter;
    private final AiServiceProperties properties;
    private final UsageQuotaService quotas;

    public GenerationTransactions(ActiveUsers users, ConversationRepository conversations, MessageRepository messages,
                                  SubmissionRepository submissions, ConversationService conversationService,
                                  ConversationEvidenceService evidenceWriter, AiServiceProperties properties,
                                  UsageQuotaService quotas) {
        this.users = users;
        this.conversations = conversations;
        this.messages = messages;
        this.submissions = submissions;
        this.conversationService = conversationService;
        this.evidenceWriter = evidenceWriter;
        this.properties = properties;
        this.quotas = quotas;
    }

    public record Generation(UUID submissionId, UUID attemptId, UUID conversationId, UUID userMessageId,
                             UUID clientMessageId, String title, UUID assistantMessageId, List<ContextMessage> context,
                             List<String> recentResources, Turn lastTurn) {}

    /** Local routing only. References are re-resolved for this owner on every turn. */
    public record Turn(String question, List<String> cards, List<String> memory, List<java.util.Map<String, Object>> evidence) {
        public Turn(String question, List<String> cards) { this(question, cards, List.of(), List.of()); }
        public Turn(String question, List<String> cards, List<String> memory) {
            this(question, cards, memory, List.of());
        }
        static final Turn EMPTY = new Turn("", List.of());
    }

    private record History(List<ContextMessage> context, List<String> recentResources, Turn lastTurn) {}

    @Transactional
    public Generation begin(Long userId, SubmitMessageRequest request) {
        // The user lock serializes first sends without a conversation and coordinates account deletion.
        users.requireForUpdate(userId);
        UUID conversationId = request.conversationId() == null
                ? submissions.findConversationId(userId, request.clientMessageId()).orElse(null)
                : request.conversationId();
        Conversation conversation = conversationId == null ? null : lock(userId, conversationId);
        ConversationSubmission submission = submissions.findByUserIdAndClientMessageId(userId, request.clientMessageId())
                .orElse(null);
        if (submission != null) {
            checkRetry(submission, request);
            if (submission.getStatus() == SubmissionStatus.COMPLETED) {
                return result(submission, new History(List.of(), List.of(), Turn.EMPTY));
            }
        }

        quotas.consumeChat(userId, request.clientMessageId().toString());
        quotas.acquireSlot(userId, "chat:" + request.clientMessageId(), nowLease());

        if (conversation == null) {
            UUID id = conversationService.create(userId, new ConversationTitleRequest(title(request.content()))).id();
            conversation = lock(userId, id);
        }

        Instant now = Instant.now();
        var running = submissions.findByConversationIdAndStatus(conversation.getId(), SubmissionStatus.RUNNING);
        if (running.isPresent()) {
            ConversationSubmission previous = running.get();
            if (previous.getLeaseUntil().isAfter(now)) {
                throw new ConflictException("A response is already being generated for this conversation");
            }
            previous.fail();
            submissions.flush(); // Release the partial unique index before claiming a new attempt.
        }

        if (submission == null) {
            UUID messageId = conversationService.appendUserMessage(userId, conversation.getId(), request.content(),
                    request.clientMessageId()).id();
            submission = new ConversationSubmission(userId, conversation, request.clientMessageId(),
                    messages.getReferenceById(messageId), request.conversationId() == null, request.contextFingerprint());
        }
        submission.start(now.plus(properties.generationTimeout()).plusSeconds(15));
        submissions.save(submission);
        return result(submission, context(userId, conversation.getId(), submission));
    }

    @Transactional
    public UUID complete(Long userId, Generation generation, String answer) {
        return complete(userId, generation, answer, null);
    }

    @Transactional
    public UUID complete(Long userId, Generation generation, String answer, String platformResources) {
        return complete(userId, generation, answer, platformResources, null, null);
    }

    @Transactional
    public UUID complete(Long userId, Generation generation, String answer, String platformResources,
                         String citationMetadata, String activityStages) {
        return complete(userId, generation, answer, platformResources, citationMetadata, activityStages, null);
    }

    @Transactional
    public UUID complete(Long userId, Generation generation, String answer, String platformResources,
                         String citationMetadata, String activityStages, tools.jackson.databind.JsonNode evidence) {
        return complete(userId, generation, answer, platformResources, citationMetadata, activityStages, evidence, null);
    }

    @Transactional
    public UUID complete(Long userId, Generation generation, String answer, String platformResources,
                         String citationMetadata, String activityStages, tools.jackson.databind.JsonNode evidence,
                         String toolEvents) {
        lock(userId, generation.conversationId());
        ConversationSubmission submission = submissions.findById(generation.submissionId())
                .orElseThrow(() -> new NotFoundException("Submission not found"));
        if (!generation.attemptId().equals(submission.getAttemptId())
                || !submission.getLeaseUntil().isAfter(Instant.now())) {
            throw new ConflictException("Generation attempt expired");
        }
        var saved = conversationService.appendAssistantMessage(userId, generation.conversationId(), answer, platformResources, citationMetadata, activityStages, toolEvents);
        evidenceWriter.persist(
                messages.findById(saved.id()).orElseThrow(() -> new NotFoundException("Message not found")), evidence);
        submission.complete(saved.id());
        quotas.recordChatTools(userId, generation.submissionId() + ":" + generation.attemptId(), toolEvents);
        quotas.releaseSlot(userId, "chat:" + generation.clientMessageId());
        return saved.id();
    }

    @Transactional
    public void fail(Generation generation) {
        fail(generation, null);
    }

    @Transactional
    public void fail(Generation generation, String toolEvents) {
        int updated = submissions.failAttempt(generation.submissionId(), generation.attemptId());
        submissions.findById(generation.submissionId()).ifPresent(submission -> {
            quotas.recordChatTools(submission.getUserId(), generation.submissionId() + ":" + generation.attemptId(), toolEvents);
            if (updated == 1) {
                quotas.releaseSlot(submission.getUserId(), "chat:" + generation.clientMessageId());
            }
        });
    }

    private Instant nowLease() {
        return Instant.now().plus(properties.generationTimeout()).plusSeconds(15);
    }

    private static void checkRetry(ConversationSubmission submission, SubmitMessageRequest request) {
        boolean sameConversation = request.conversationId() == null ? submission.isStartedConversation()
                : request.conversationId().equals(submission.getConversation().getId());
        if (!sameConversation || !submission.getUserMessage().getContent().equals(request.content())
                || !java.util.Objects.equals(submission.getPlatformContextFingerprint(), request.contextFingerprint())) {
            throw new ConflictException("Client message ID already used for a different submission");
        }
    }

    private Conversation lock(Long userId, UUID id) {
        return conversations.findForUpdateByIdAndUserId(id, userId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));
    }

    private History context(Long userId, UUID conversationId, ConversationSubmission submission) {
        var current = submission.getUserMessage();
        List<Message> recent = messages.findByConversationIdAndConversationUserIdAndSequenceNumberLessThanEqualOrderBySequenceNumberDesc(
                conversationId, userId, current.getSequenceNumber(), PageRequest.of(0, properties.contextMessageLimit()));
        var selected = new ArrayList<ContextMessage>(recent.size());
        selected.add(toContext(current));
        if (recent.size() < 3) return new History(List.copyOf(selected), List.of(), Turn.EMPTY);

        // Use the committed answer ID, not proximity alone. An old retry can finish after a later turn.
        var turns = submissions.recentTurns(userId, conversationId, recent.stream()
                        .filter(m -> m.getRole() == MessageRole.USER).map(Message::getId).toList())
                .stream().collect(Collectors.toMap(SubmissionRepository.Turn::getUserMessageId, Function.identity()));
        var answers = new HashMap<UUID, Message>();
        var recentResources = new LinkedHashSet<String>();
        var memory = new LinkedHashSet<String>();
        boolean samePage = true;
        Turn lastTurn = Turn.EMPTY;
        for (int i = 1; i < recent.size(); i++) {
            var message = recent.get(i);
            if (message.getRole() == MessageRole.ASSISTANT) {
                answers.put(message.getId(), message);
                continue;
            }
            var turn = turns.get(message.getId());
            // Research and legacy history have no streaming submission. Require a complete adjacent pair.
            var answer = answers.remove(turn == null ? recent.get(i - 1).getId() : turn.getAssistantMessageId());
            if (answer == null) continue;
            samePage &= java.util.Objects.equals(submission.getPlatformContextFingerprint(),
                    turn == null ? null : turn.getFingerprint());
            if (samePage && i == 2 && recent.get(1).getId().equals(answer.getId())) {
                lastTurn = new Turn(message.getContent(), PlatformComponent.decode(answer.getPlatformResources())
                        .stream().map(PlatformComponent::resourceId).toList(), List.of(),
                        evidenceWriter.prior(userId, answer.getId()));
            }
            // Ordered identities only. Private keys never leave Spring.
            if (samePage && i <= 16) {
                memory.addAll(PlatformComponent.memory(answer.getPlatformResources()));
                if (answer.getCitationMetadata() != null) {
                    try {
                        for (var cite : CITATIONS.readTree(answer.getCitationMetadata())) {
                            for (var observation : cite.path("observations")) {
                                String symbol = observation.path("symbol").asString("");
                                if (symbol.matches("[A-Z0-9][A-Z0-9.-]{0,19}")) memory.add("company:" + symbol);
                            }
                            String id = cite.path("documentIdentifier").asString("");
                            String title = cite.path("title").asString("");
                            if ("SEC_EDGAR".equals(cite.path("provider").asString(""))
                                    && "sec_filing_document".equals(cite.path("type").asString(""))
                                    && id.matches("[0-9]{10}-[0-9]{2}-[0-9]{6}")
                                    && title.matches("[A-Z0-9][A-Z0-9.-]{0,19} · [A-Z0-9 -]{1,14}(/A)? · [0-9-]{10}"))
                                memory.add("filing:" + id + ":" + title);
                            if ("sapios-rag".equals(cite.path("provider").asString("")) && id.matches("[a-f0-9]{64}"))
                                memory.add("document:" + id);
                        }
                    } catch (tools.jackson.core.JacksonException ignored) { /* Legacy metadata is not evidence. */ }
                }
            }
            // Keep account counters and inferred progress out of subsequent model history.
            if (answer.getPlatformResources() != null && answer.getPlatformResources().startsWith(PlatformComponent.PRIVATE_PREFIX)) {
                continue;
            }
            if (samePage && selected.size() / 2 < 4) {
                PlatformComponent.decode(answer.getPlatformResources()).stream()
                        .map(PlatformComponent::resourceId).forEach(recentResources::add);
            }
            selected.add(toContext(answer));
            selected.add(toContext(message));
        }
        return new History(List.copyOf(selected.reversed()), List.copyOf(recentResources),
                new Turn(lastTurn.question(), lastTurn.cards(), List.copyOf(memory), lastTurn.evidence()));
    }

    private static ContextMessage toContext(Message message) {
        return new ContextMessage(message.getRole().name().toLowerCase(Locale.ROOT), message.getContent());
    }

    private static Generation result(ConversationSubmission submission, History history) {
        return new Generation(submission.getId(), submission.getAttemptId(), submission.getConversation().getId(),
                submission.getUserMessage().getId(), submission.getClientMessageId(), submission.getConversation().getTitle(),
                submission.getAssistantMessageId(), history.context(), history.recentResources(), history.lastTurn());
    }

    private static String title(String content) {
        String normalized = content.replaceAll("(?U)\\s+", " ").strip();
        if (normalized.isEmpty()) {
            return "New conversation";
        }
        int end = Math.min(normalized.length(), Conversation.MAX_TITLE_LENGTH);
        if (end < normalized.length() && Character.isHighSurrogate(normalized.charAt(end - 1))) {
            end--;
        }
        return normalized.substring(0, end).stripTrailing();
    }
}
