"use client";

import { useState } from "react";
import { createThesisReview, type ReviewVerdict, type ThesisReview } from "@/lib/theses";

/** Review history of a saved thesis and the form that logs a new review. */
export function useThesisReviews(thesisId: number | null, initial: ThesisReview[], onReviewed: (verdict: ReviewVerdict) => void) {
  const [reviews, setReviews] = useState(initial);
  const [verdict, setVerdict] = useState<ReviewVerdict>("STILL_VALID");
  const [note, setNote] = useState("");
  const [adding, setAdding] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    if (!thesisId) {
      return;
    }
    setAdding(true);
    setError(null);
    try {
      const created = await createThesisReview(thesisId, { verdict, note: note.trim() || undefined });
      setReviews((current) => [created, ...current]);
      onReviewed(created.verdict);
      setNote("");
      setVerdict("STILL_VALID");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save this review.");
    } finally {
      setAdding(false);
    }
  }

  return { reviews, verdict, setVerdict, note, setNote, adding, error, submit };
}

export type ThesisReviews = ReturnType<typeof useThesisReviews>;
