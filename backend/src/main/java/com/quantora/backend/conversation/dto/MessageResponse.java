package com.quantora.backend.conversation.dto;

import com.quantora.backend.conversation.entity.Message;
import com.quantora.backend.conversation.entity.MessageRole;

import java.time.Instant;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        UUID conversationId,
        MessageRole role,
        String content,
        Instant createdAt,
        long sequenceNumber,
        UUID clientMessageId
) {
    public static MessageResponse from(Message message) {
        return new MessageResponse(message.getId(), message.getConversation().getId(), message.getRole(),
                message.getContent(), message.getCreatedAt(), message.getSequenceNumber(), message.getClientMessageId());
    }
}
