package com.quantora.backend.conversation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SubmitMessageRequest(
        UUID conversationId,
        @NotNull UUID clientMessageId,
        @NotBlank @Size(max = 8000) @Pattern(regexp = "[^\\x00]*", message = "must not contain a null character")
        String content
) {}
