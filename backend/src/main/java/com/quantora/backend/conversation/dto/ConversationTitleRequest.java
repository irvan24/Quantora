package com.quantora.backend.conversation.dto;

import com.quantora.backend.conversation.entity.Conversation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConversationTitleRequest(@NotBlank @Size(max = Conversation.MAX_TITLE_LENGTH) String title) {

    public ConversationTitleRequest {
        if (title != null) {
            title = title.strip();
        }
    }
}
