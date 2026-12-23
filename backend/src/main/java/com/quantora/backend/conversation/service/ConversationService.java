package com.quantora.backend.conversation.service;

import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.common.web.PageResponse;
import com.quantora.backend.conversation.dto.ConversationResponse;
import com.quantora.backend.conversation.dto.ConversationTitleRequest;
import com.quantora.backend.conversation.dto.MessageResponse;
import com.quantora.backend.conversation.entity.Conversation;
import com.quantora.backend.conversation.entity.Message;
import com.quantora.backend.conversation.entity.MessageRole;
import com.quantora.backend.conversation.repository.ConversationRepository;
import com.quantora.backend.conversation.repository.MessageRepository;
import com.quantora.backend.user.event.AccountDeletedEvent;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ConversationService {

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ActiveUsers activeUsers;
    private final tools.jackson.databind.ObjectMapper json;
    private final ConversationEvidenceService evidence;

    public ConversationService(ConversationRepository conversations, MessageRepository messages, ActiveUsers activeUsers,
                               tools.jackson.databind.ObjectMapper json, ConversationEvidenceService evidence) {
        this.json = json;
        this.conversations = conversations;
        this.messages = messages;
        this.activeUsers = activeUsers;
        this.evidence = evidence;
    }

    @Transactional
    public ConversationResponse create(Long userId, ConversationTitleRequest request) {
        Conversation conversation = new Conversation(activeUsers.requireForUpdate(userId), request.title());
        return ConversationResponse.from(conversations.save(conversation));
    }

    @Transactional(readOnly = true)
    public PageResponse<ConversationResponse> list(Long userId, String query, Pageable pageable) {
        activeUsers.require(userId);
        String title = query == null ? "" : query.strip();
        var page = title.isEmpty() ? conversations.findAllByUserId(userId, pageable)
                : conversations.findAllByUserIdAndTitleContainingIgnoreCase(userId, title, pageable);
        return PageResponse.of(page, ConversationResponse::from);
    }

    @Transactional(readOnly = true)
    public ConversationResponse get(Long userId, UUID conversationId) {
        activeUsers.require(userId);
        return ConversationResponse.from(requireOwned(userId, conversationId));
    }

    @Transactional
    public ConversationResponse rename(Long userId, UUID conversationId, ConversationTitleRequest request) {
        Conversation conversation = lockOwned(userId, conversationId);
        conversation.rename(request.title());
        return ConversationResponse.from(conversation);
    }

    @Transactional
    public void delete(Long userId, UUID conversationId) {
        conversations.delete(lockOwned(userId, conversationId));
    }

    @Transactional(readOnly = true)
    public PageResponse<MessageResponse> listMessages(Long userId, UUID conversationId, Pageable pageable) {
        activeUsers.require(userId);
        requireOwned(userId, conversationId);
        var page = messages.findAllByConversationIdAndConversationUserId(conversationId, userId, pageable);
        var counts = evidence.counts(page.getContent().stream().map(Message::getId).toList());
        return PageResponse.of(page, message -> {
            var tally = counts.get(message.getId());
            return MessageResponse.from(message, json, tally == null ? null : tally.asDto());
        });
    }

    @Transactional
    public MessageResponse appendUserMessage(Long userId, UUID conversationId, String content, UUID clientMessageId) {
        Conversation conversation = lockOwned(userId, conversationId);
        validateContent(content);
        if (clientMessageId != null) {
            var existing = messages.findByConversationIdAndClientMessageId(conversationId, clientMessageId);
            if (existing.isPresent()) {
                Message message = existing.get();
                if (!message.getContent().equals(content)) {
                    throw new ConflictException("Client message ID already used for different content");
                }
                return MessageResponse.from(message, json);
            }
        }
        return append(conversation, MessageRole.USER, content, clientMessageId, null, null, null, null);
    }

    @Transactional
    public MessageResponse appendAssistantMessage(Long userId, UUID conversationId, String content) {
        return appendAssistantMessage(userId, conversationId, content, null);
    }

    @Transactional
    public MessageResponse appendAssistantMessage(Long userId, UUID conversationId, String content, String platformResources) {
        return appendAssistantMessage(userId, conversationId, content, platformResources, null);
    }

    @Transactional
    public MessageResponse appendAssistantMessage(Long userId, UUID conversationId, String content,
                                                  String platformResources, String citationMetadata) {
        return appendAssistantMessage(userId, conversationId, content, platformResources, citationMetadata, null);
    }

    @Transactional
    public MessageResponse appendAssistantMessage(Long userId, UUID conversationId, String content,
                                                  String platformResources, String citationMetadata, String activityStages) {
        return appendAssistantMessage(userId, conversationId, content, platformResources, citationMetadata, activityStages, null);
    }

    @Transactional
    public MessageResponse appendAssistantMessage(Long userId, UUID conversationId, String content,
                                                  String platformResources, String citationMetadata, String activityStages,
                                                  String toolEvents) {
        Conversation conversation = lockOwned(userId, conversationId);
        validateContent(content);
        return append(conversation, MessageRole.ASSISTANT, content, null, platformResources, citationMetadata, activityStages, toolEvents);
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeleted(AccountDeletedEvent event) {
        activeUsers.requireForUpdate(event.userId());
        conversations.deleteOwnedConversations(event.userId());
    }

    private MessageResponse append(Conversation conversation, MessageRole role, String content, UUID clientMessageId, String platformResources, String citationMetadata, String activityStages) {
        return append(conversation, role, content, clientMessageId, platformResources, citationMetadata, activityStages, null);
    }

    private MessageResponse append(Conversation conversation, MessageRole role, String content, UUID clientMessageId, String platformResources, String citationMetadata, String activityStages, String toolEvents) {
        // The parent row lock serializes sequence allocation and idempotent retries.
        long sequence = messages.lastSequenceNumber(conversation.getId()) + 1;
        Message message = messages.save(new Message(conversation, role, content, sequence, clientMessageId, platformResources, citationMetadata, activityStages, toolEvents));
        conversation.markActivity(message.getCreatedAt());
        return MessageResponse.from(message, json);
    }

    private static void validateContent(String content) {
        if (content == null || content.isBlank()) {
            throw new BadRequestException("Message content must not be blank");
        }
    }

    private Conversation requireOwned(Long userId, UUID conversationId) {
        return conversations.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));
    }

    private Conversation lockOwned(Long userId, UUID conversationId) {
        activeUsers.require(userId);
        return conversations.findForUpdateByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new NotFoundException("Conversation not found"));
    }
}
