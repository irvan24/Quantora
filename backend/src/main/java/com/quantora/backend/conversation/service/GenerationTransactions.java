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
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class GenerationTransactions {

    private final ActiveUsers users;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final SubmissionRepository submissions;
    private final ConversationService conversationService;
    private final AiServiceProperties properties;

    public GenerationTransactions(ActiveUsers users, ConversationRepository conversations, MessageRepository messages,
                                  SubmissionRepository submissions, ConversationService conversationService,
                                  AiServiceProperties properties) {
        this.users = users;
        this.conversations = conversations;
        this.messages = messages;
        this.submissions = submissions;
        this.conversationService = conversationService;
        this.properties = properties;
    }

    public record Generation(UUID submissionId, UUID attemptId, UUID conversationId, UUID userMessageId,
                             UUID clientMessageId, String title, UUID assistantMessageId, List<ContextMessage> context,
                             List<String> recentResources) {}

    private record History(List<ContextMessage> context, List<String> recentResources) {}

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
                return result(submission, new History(List.of(), List.of()));
            }
        }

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
        return result(submission, context(userId, conversation.getId(), submission.getUserMessage()));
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
        lock(userId, generation.conversationId());
        ConversationSubmission submission = submissions.findById(generation.submissionId())
                .orElseThrow(() -> new NotFoundException("Submission not found"));
        if (!generation.attemptId().equals(submission.getAttemptId())
                || !submission.getLeaseUntil().isAfter(Instant.now())) {
            throw new ConflictException("Generation attempt expired");
        }
        UUID assistantId = conversationService.appendAssistantMessage(userId, generation.conversationId(), answer, platformResources, citationMetadata, activityStages).id();
        submission.complete(assistantId);
        return assistantId;
    }

    @Transactional
    public void fail(Generation generation) {
        submissions.failAttempt(generation.submissionId(), generation.attemptId());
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

    private History context(Long userId, UUID conversationId, Message current) {
        List<Message> recent = messages.findByConversationIdAndConversationUserIdAndSequenceNumberLessThanEqualOrderBySequenceNumberDesc(
                conversationId, userId, current.getSequenceNumber(), PageRequest.of(0, properties.contextMessageLimit()));
        List<ContextMessage> selected = new ArrayList<>(recent.size());
        recent.forEach(message -> selected.add(toContext(message)));
        // The database page may begin in the middle of a turn. FastAPI applies the model token budget.
        while (selected.size() > 1 && selected.getLast().role().equals("assistant")) {
            selected.removeLast();
        }
        List<String> recentResources = recent.stream().filter(message -> message.getRole() == MessageRole.ASSISTANT)
                .limit(4).flatMap(message -> PlatformComponent.decode(message.getPlatformResources()).stream())
                .map(PlatformComponent::resourceId).distinct().toList();
        return new History(List.copyOf(selected.reversed()), recentResources);
    }

    private static ContextMessage toContext(Message message) {
        return new ContextMessage(message.getRole().name().toLowerCase(Locale.ROOT), message.getContent());
    }

    private static Generation result(ConversationSubmission submission, History history) {
        return new Generation(submission.getId(), submission.getAttemptId(), submission.getConversation().getId(),
                submission.getUserMessage().getId(), submission.getClientMessageId(), submission.getConversation().getTitle(),
                submission.getAssistantMessageId(), history.context(), history.recentResources());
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
