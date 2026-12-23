package com.quantora.backend.reflect.dto;

import com.quantora.backend.reflect.entity.ThesisDraft;

import java.time.LocalDateTime;

public record ThesisDraftResponse(String symbol, String content, LocalDateTime updatedAt) {

    public static ThesisDraftResponse from(ThesisDraft draft) {
        return new ThesisDraftResponse(draft.getSymbol(), draft.getContent(), draft.getUpdatedAt());
    }
}
