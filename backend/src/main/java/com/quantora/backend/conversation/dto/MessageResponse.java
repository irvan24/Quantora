package com.quantora.backend.conversation.dto;

import com.quantora.backend.platform.PlatformComponent;
import com.quantora.backend.conversation.entity.Message;
import com.quantora.backend.conversation.entity.MessageRole;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;
import java.util.List;

public record MessageResponse(
        UUID id,
        UUID conversationId,
        MessageRole role,
        String content,
        Instant createdAt,
        long sequenceNumber,
        UUID clientMessageId,
        List<PlatformComponent> components,
        @JsonInclude(JsonInclude.Include.NON_NULL) JsonNode citations,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> activity,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<PublicTools.Tool> tools,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer evidenceCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer evidenceDocuments
) {
    public static MessageResponse from(Message message, ObjectMapper json) {
        return from(message, json, null);
    }

    public static MessageResponse from(Message message, ObjectMapper json,
                                       EvidenceCounts evidence) {
        return new MessageResponse(message.getId(), message.getConversation().getId(), message.getRole(),
                message.getContent(), message.getCreatedAt(), message.getSequenceNumber(), message.getClientMessageId(),
                PlatformComponent.decode(message.getPlatformResources()),
                message.getCitationMetadata() == null ? null : json.readTree(message.getCitationMetadata()),
                message.getActivityStages() == null ? List.of() : List.of(message.getActivityStages().split(",")),
                PublicTools.decode(message.getToolEvents(), json),
                evidence == null || evidence.passages() == 0 ? null : evidence.passages(),
                evidence == null || evidence.documents() == 0 ? null : evidence.documents());
    }
}
