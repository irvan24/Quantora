package com.quantora.backend.conversation.dto;

import com.quantora.backend.platform.PlatformRegistry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SubmitMessageRequest(
        UUID conversationId,
        @NotNull UUID clientMessageId,
        @NotBlank @Size(max = 8000) @Pattern(regexp = "[^\\x00]*", message = "must not contain a null character")
        String content,
        @Valid PlatformRegistry.Context platformContext
) {
    public SubmitMessageRequest(UUID conversationId, UUID clientMessageId, String content) {
        this(conversationId, clientMessageId, content, null);
    }

    public String contextFingerprint() {
        if (platformContext == null) return null;
        try {
            var hash = java.security.MessageDigest.getInstance("SHA-256");
            for (String value : new String[]{platformContext.section(), platformContext.resourceType(),
                    platformContext.resourceId(), platformContext.symbol(), platformContext.exchange()}) {
                byte[] bytes = value == null ? new byte[0] : value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                hash.update(java.nio.ByteBuffer.allocate(4).putInt(value == null ? -1 : bytes.length).array());
                hash.update(bytes);
            }
            return java.util.HexFormat.of().formatHex(hash.digest());
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
