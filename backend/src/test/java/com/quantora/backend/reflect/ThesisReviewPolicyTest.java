package com.quantora.backend.reflect;

import com.quantora.backend.reflect.entity.ThesisReview;
import com.quantora.backend.reflect.enums.ReviewVerdict;
import com.quantora.backend.reflect.enums.ThesisStatus;
import com.quantora.backend.reflect.service.ThesisReviewPolicy;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ThesisReviewPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 29, 12, 0);

    @Test
    void anActiveThesisNeedsReviewUntilConfirmedAndAgainAfterNinetyDays() {
        assertThat(ThesisReviewPolicy.effectiveStatus(ThesisStatus.ACTIVE, null, NOW)).isEqualTo(ThesisStatus.NEEDS_REVIEW);
        assertThat(ThesisReviewPolicy.effectiveStatus(ThesisStatus.ACTIVE, review(ReviewVerdict.STILL_VALID, NOW.minusDays(89)), NOW))
                .isEqualTo(ThesisStatus.ACTIVE);
        assertThat(ThesisReviewPolicy.effectiveStatus(ThesisStatus.ACTIVE, review(ReviewVerdict.STILL_VALID, NOW.minusDays(91)), NOW))
                .isEqualTo(ThesisStatus.NEEDS_REVIEW);
    }

    @Test
    void draftsAndArchivedThesesNeverNeedReview() {
        assertThat(ThesisReviewPolicy.effectiveStatus(ThesisStatus.DRAFT, null, NOW)).isEqualTo(ThesisStatus.DRAFT);
        assertThat(ThesisReviewPolicy.effectiveStatus(ThesisStatus.ARCHIVED, null, NOW)).isEqualTo(ThesisStatus.ARCHIVED);
    }

    @Test
    void reviewsMoveSavedThesesButLeaveDraftsAlone() {
        assertThat(ThesisReviewPolicy.afterReview(ThesisStatus.ACTIVE, ReviewVerdict.WATCHING)).isEqualTo(ThesisStatus.NEEDS_REVIEW);
        assertThat(ThesisReviewPolicy.afterReview(ThesisStatus.NEEDS_REVIEW, ReviewVerdict.STILL_VALID)).isEqualTo(ThesisStatus.ACTIVE);
        assertThat(ThesisReviewPolicy.afterReview(ThesisStatus.DRAFT, ReviewVerdict.INVALIDATED)).isEqualTo(ThesisStatus.DRAFT);
    }

    @Test
    void savingAnEditDoesNotClearANeededReview() {
        assertThat(ThesisReviewPolicy.afterSave(ThesisStatus.NEEDS_REVIEW, ThesisStatus.ACTIVE)).isEqualTo(ThesisStatus.NEEDS_REVIEW);
        assertThat(ThesisReviewPolicy.afterSave(ThesisStatus.NEEDS_REVIEW, ThesisStatus.DRAFT)).isEqualTo(ThesisStatus.DRAFT);
        assertThat(ThesisReviewPolicy.afterSave(null, null)).isEqualTo(ThesisStatus.ACTIVE);
        assertThat(ThesisReviewPolicy.afterSave(ThesisStatus.DRAFT, null)).isEqualTo(ThesisStatus.DRAFT);
    }

    private static ThesisReview review(ReviewVerdict verdict, LocalDateTime createdAt) {
        return ThesisReview.builder().verdict(verdict).createdAt(createdAt).build();
    }
}
