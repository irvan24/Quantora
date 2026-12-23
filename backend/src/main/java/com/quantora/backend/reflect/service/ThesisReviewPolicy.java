package com.quantora.backend.reflect.service;

import com.quantora.backend.reflect.entity.ThesisReview;
import com.quantora.backend.reflect.enums.ReviewVerdict;
import com.quantora.backend.reflect.enums.ThesisStatus;

import java.time.Duration;
import java.time.LocalDateTime;

/** Pure rules for thesis status transitions and review due dates. */
public final class ThesisReviewPolicy {

    static final Duration CONFIRMATION_LIFETIME = Duration.ofDays(90);

    private ThesisReviewPolicy() {
    }

    /**
     * What the user sees. An active thesis that was never reviewed, or whose last confirmation
     * is older than {@link #CONFIRMATION_LIFETIME}, needs review.
     */
    public static ThesisStatus effectiveStatus(ThesisStatus stored, ThesisReview latestReview, LocalDateTime now) {
        if (stored != ThesisStatus.ACTIVE) {
            return stored;
        }
        if (latestReview == null || latestReview.getVerdict() != ReviewVerdict.STILL_VALID) {
            return ThesisStatus.NEEDS_REVIEW;
        }
        return latestReview.getCreatedAt().isBefore(now.minus(CONFIRMATION_LIFETIME))
                ? ThesisStatus.NEEDS_REVIEW
                : ThesisStatus.ACTIVE;
    }

    /** Drafts and archived theses keep their status; a saved thesis follows the verdict. */
    public static ThesisStatus afterReview(ThesisStatus current, ReviewVerdict verdict) {
        if (current == ThesisStatus.DRAFT || current == ThesisStatus.ARCHIVED) {
            return current;
        }
        return verdict == ReviewVerdict.STILL_VALID ? ThesisStatus.ACTIVE : ThesisStatus.NEEDS_REVIEW;
    }

    /**
     * Saving an edit does not confirm a thesis: only a review clears {@code NEEDS_REVIEW}.
     * A missing status keeps the current one.
     */
    public static ThesisStatus afterSave(ThesisStatus current, ThesisStatus requested) {
        if (requested == null) {
            return current == null ? ThesisStatus.ACTIVE : current;
        }
        if (requested == ThesisStatus.ACTIVE && current == ThesisStatus.NEEDS_REVIEW) {
            return ThesisStatus.NEEDS_REVIEW;
        }
        return requested;
    }
}
