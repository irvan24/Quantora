package com.quantora.backend.reflect.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ThesisDraftRequest(
        @NotBlank(message = "Draft content is required")
        @Size(max = 20000, message = "Draft must be at most 20000 characters")
        String content
) {
}
