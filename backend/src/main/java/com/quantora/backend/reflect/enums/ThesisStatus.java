package com.quantora.backend.reflect.enums;

/**
 * Stored lifecycle of a thesis. {@code NEEDS_REVIEW} is set when a review does not confirm the
 * thesis; a thesis whose confirmation went stale is reported as needing review without being
 * rewritten (see {@code ThesisReviewPolicy}).
 */
public enum ThesisStatus {
    DRAFT,
    ACTIVE,
    NEEDS_REVIEW,
    ARCHIVED
}
