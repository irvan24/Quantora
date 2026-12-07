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

    public ConversationService(ConversationRepository conversations, MessageRepository messages, ActiveUsers activeUsers) {
        this.conversations = conversations;
        this.messages = messages;
        this.activeUsers = activeUsers;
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
        return PageResponse.of(messages.findAllByConversationIdAndConversationUserId(conversationId, userId, pageable),
                MessageResponse::from);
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
                return MessageResponse.from(message);
            }
        }
        return append(conversation, MessageRole.USER, content, clientMessageId);
    }

    @Transactional
    public MessageResponse appendAssistantMessage(Long userId, UUID conversationId, String content) {
        Conversation conversation = lockOwned(userId, conversationId);
        validateContent(content);
        return append(conversation, MessageRole.ASSISTANT, content, null);
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAccountDeleted(AccountDeletedEvent event) {
        activeUsers.requireForUpdate(event.userId());
        conversations.deleteOwnedConversations(event.userId());
    }

    private MessageResponse append(Conversation conversation, MessageRole role, String content, UUID clientMessageId) {
        // The parent row lock serializes sequence allocation and idempotent retries.
        long sequence = messages.lastSequenceNumber(conversation.getId()) + 1;
        Message message = messages.save(new Message(conversation, role, content, sequence, clientMessageId));
        conversation.markActivity(message.getCreatedAt());
        return MessageResponse.from(message);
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
