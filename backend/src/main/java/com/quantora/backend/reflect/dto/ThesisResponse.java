package com.quantora.backend.reflect.dto;

import com.quantora.backend.reflect.entity.InvestmentThesis;
import com.quantora.backend.reflect.enums.ThesisStatus;

import java.time.LocalDateTime;

/**
 * {@code status} is the stored lifecycle; {@code needsReview} also covers a saved thesis
 * whose last confirmation went stale.
 */
public record ThesisResponse(
        Long id,
        String title,
        String symbol,
        String thesisBody,
        String invalidation,
        String points,
        ThesisStatus status,
        boolean needsReview,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ThesisResponse from(InvestmentThesis thesis, ThesisStatus effectiveStatus) {
        return new ThesisResponse(
                thesis.getId(),
                thesis.getTitle(),
                thesis.getSymbol(),
                thesis.getThesisBody(),
                thesis.getInvalidation(),
                thesis.getPoints(),
                thesis.getStatus(),
                effectiveStatus == ThesisStatus.NEEDS_REVIEW,
                thesis.getCreatedAt(),
                thesis.getUpdatedAt()
        );
    }
}
