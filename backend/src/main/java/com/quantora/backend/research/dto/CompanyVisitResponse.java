package com.quantora.backend.research.dto;

import com.quantora.backend.research.entity.CompanyVisit;
import com.quantora.backend.research.enums.ResearchArea;

import java.time.LocalDateTime;
import java.util.List;

public record CompanyVisitResponse(
        String symbol,
        int maxSectionRank,
        int viewCount,
        LocalDateTime firstViewedAt,
        LocalDateTime lastViewedAt,
        List<ResearchArea> reviewedAreas
) {
    public static CompanyVisitResponse from(CompanyVisit visit) {
        return new CompanyVisitResponse(
                visit.getSymbol(),
                visit.getMaxSectionRank(),
                visit.getViewCount(),
                visit.getFirstViewedAt(),
                visit.getLastViewedAt(),
                List.copyOf(visit.getReviewedAreas())
        );
    }
}
