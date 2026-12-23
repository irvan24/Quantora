"use client";

import { useEffect, useReducer } from "react";
import type { CompanyProfile, StatementLine } from "@/lib/instruments";
import { formatShortDate } from "@/lib/format";
import { createThesis, saveThesisDraft, updateThesis, type ReviewVerdict, type Thesis } from "@/lib/theses";
import {
  captureSnapshot,
  emptyFields,
  emptyPoint,
  fieldsFromThesis,
  serializeDraft,
  toThesisInput,
  uid,
  type Insight,
  type PointField,
  type ThesisFields,
  type ValuationSnapshot,
} from "@/components/company/thesis/thesis-model";

const DRAFT_AUTOSAVE_MS = 800;

/** "new": nothing saved yet; "draft": saved or autosaved as a draft; "saved": an active thesis. */
export type EditorStatus = "new" | "draft" | "saved";

export type EditorState = {
  thesisId: number | null;
  fields: ThesisFields;
  status: EditorStatus;
  dirty: boolean;
  editing: boolean;
  /** A review said the thesis no longer holds as written (stored NEEDS_REVIEW), not just "never reviewed". */
  needsReview: boolean;
  createdAt: string | null;
  savedAt: string | null;
  snapshot: ValuationSnapshot | null;
  note: string | null;
  error: string | null;
  saving: boolean;
};

export type LoadedThesis = {
  thesis: Thesis | null;
  draft: ThesisFields | null;
};

type Action =
  | { type: "edit"; update: (fields: ThesisFields) => ThesisFields }
  | { type: "startEditing" }
  | { type: "note"; note: string }
  | { type: "saving" }
  | { type: "saved"; thesis: Thesis; status: "draft" | "saved"; snapshot: ValuationSnapshot | null }
  | { type: "saveFailed"; error: string }
  | { type: "reviewed"; verdict: ReviewVerdict };

export function initialEditorState({ thesis, draft }: LoadedThesis): EditorState {
  const blank: EditorState = {
    thesisId: null,
    fields: emptyFields(),
    status: "new",
    dirty: false,
    editing: false,
    needsReview: false,
    createdAt: null,
    savedAt: null,
    snapshot: null,
    note: null,
    error: null,
    saving: false,
  };
  if (thesis) {
    const { fields, snapshot } = fieldsFromThesis(thesis);
    return {
      ...blank,
      thesisId: thesis.id,
      fields,
      status: thesis.status === "DRAFT" ? "draft" : "saved",
      needsReview: thesis.status === "NEEDS_REVIEW",
      createdAt: formatShortDate(thesis.createdAt),
      savedAt: formatShortDate(thesis.updatedAt ?? thesis.createdAt),
      snapshot,
    };
  }
  if (draft) {
    return { ...blank, fields: draft, status: "draft", dirty: true };
  }
  return blank;
}

function reducer(state: EditorState, action: Action): EditorState {
  switch (action.type) {
    case "edit":
      return { ...state, fields: action.update(state.fields), dirty: true, note: null };
    case "startEditing":
      return { ...state, editing: true };
    case "note":
      return { ...state, note: action.note };
    case "saving":
      return { ...state, saving: true, error: null };
    case "saved":
      return {
        ...state,
        thesisId: action.thesis.id,
        status: action.status,
        dirty: false,
        editing: action.status !== "saved",
        needsReview: action.thesis.status === "NEEDS_REVIEW",
        snapshot: action.snapshot,
        createdAt: state.createdAt ?? formatShortDate(action.thesis.createdAt),
        savedAt: formatShortDate(action.thesis.updatedAt ?? action.thesis.createdAt),
        note: null,
        saving: false,
      };
    case "saveFailed":
      return { ...state, error: action.error, saving: false };
    case "reviewed":
      return { ...state, needsReview: action.verdict !== "STILL_VALID" };
  }
}

/**
 * Thesis editing state and persistence. A thesis that was never saved is autosaved to the
 * server as a draft, so it survives a reload and follows the user to another device.
 */
export function useThesisEditor(company: CompanyProfile, lines: StatementLine[], loaded: LoadedThesis) {
  const [state, dispatch] = useReducer(reducer, loaded, initialEditorState);
  const { thesisId, dirty, fields } = state;

  useEffect(() => {
    if (thesisId != null || !dirty) {
      return;
    }
    const timer = window.setTimeout(() => {
      saveThesisDraft(company.symbol, serializeDraft(fields)).catch(() =>
        dispatch({ type: "note", note: "Your draft could not be saved yet. Check your connection." }),
      );
    }, DRAFT_AUTOSAVE_MS);
    return () => window.clearTimeout(timer);
  }, [thesisId, dirty, fields, company.symbol]);

  function edit(update: (fields: ThesisFields) => ThesisFields) {
    dispatch({ type: "edit", update });
  }

  return {
    state,
    setView: (view: string) => edit((current) => ({ ...current, view })),
    updatePoint: (field: PointField, id: string, text: string) =>
      edit((current) => ({ ...current, [field]: current[field].map((point) => (point.id === id ? { ...point, text } : point)) })),
    removePoint: (field: PointField, id: string) =>
      edit((current) => ({ ...current, [field]: current[field].filter((point) => point.id !== id) })),
    addPoint: (field: PointField) => edit((current) => ({ ...current, [field]: [...current[field], emptyPoint()] })),
    addInsight: (insight: Insight) =>
      edit((current) => {
        const points = current[insight.target];
        if (points.some((point) => point.source === insight.id)) {
          return current;
        }
        return {
          ...current,
          [insight.target]: [...points.filter((point) => point.text.trim()), { id: uid(), text: insight.text, source: insight.id }],
        };
      }),
    startEditing: () => dispatch({ type: "startEditing" }),
    markReviewed: (verdict: ReviewVerdict) => dispatch({ type: "reviewed", verdict }),
    async persist(next: "draft" | "saved") {
      if (!state.fields.view.trim()) {
        dispatch({ type: "note", note: "Write your view before saving." });
        return;
      }
      dispatch({ type: "saving" });
      // The valuation snapshot is frozen the first time the thesis is saved as active.
      const frozen = state.snapshot ?? captureSnapshot(company, lines);
      const snapshot = next === "saved" ? frozen : state.snapshot;
      const input = toThesisInput(company, state.fields, next === "saved" ? "ACTIVE" : "DRAFT", snapshot);
      try {
        const saved = state.thesisId ? await updateThesis(state.thesisId, input) : await createThesis(input);
        dispatch({ type: "saved", thesis: saved, status: next, snapshot });
      } catch (err) {
        dispatch({ type: "saveFailed", error: err instanceof Error ? err.message : "Could not save this thesis." });
      }
    },
  };
}

export type ThesisEditor = ReturnType<typeof useThesisEditor>;
