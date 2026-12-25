"use client";

import { useEffect, useRef, useState } from "react";
import { deleteConversation, renameConversation, type Conversation } from "@/lib/sapio-api";

export type ConversationAction = { conversation: Conversation; kind: "rename" | "delete" };

export function ConversationDialog({
  action,
  onClose,
  onRenamed,
  onDeleted,
}: {
  action: ConversationAction | null;
  onClose: () => void;
  onRenamed: (id: string, title: string) => void;
  onDeleted: (id: string) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    if (action && dialog.current && !dialog.current.open) dialog.current.showModal();
  }, [action]);

  return (
    <dialog
      ref={dialog}
      aria-labelledby="sapio-action-title"
      onClose={onClose}
      className="m-auto w-[min(calc(100%-2rem),420px)] rounded-2xl border border-edge bg-panel p-5 text-foreground backdrop:bg-black/60"
    >
      {action && (
        <ConversationActionForm
          key={`${action.kind}-${action.conversation.id}`}
          action={action}
          onCancel={() => dialog.current?.close()}
          onRenamed={onRenamed}
          onDeleted={onDeleted}
          onDone={() => dialog.current?.close()}
        />
      )}
    </dialog>
  );
}

function ConversationActionForm({
  action,
  onCancel,
  onRenamed,
  onDeleted,
  onDone,
}: {
  action: ConversationAction;
  onCancel: () => void;
  onRenamed: (id: string, title: string) => void;
  onDeleted: (id: string) => void;
  onDone: () => void;
}) {
  const [title, setTitle] = useState(action.conversation.title);
  const [error, setError] = useState(false);
  const [busy, setBusy] = useState(false);

  async function apply() {
    if (busy || (action.kind === "rename" && !title.trim())) return;
    setBusy(true);
    setError(false);
    try {
      if (action.kind === "rename") {
        const updated = await renameConversation(action.conversation.id, title.trim());
        onRenamed(updated.id, updated.title);
      } else {
        await deleteConversation(action.conversation.id);
        onDeleted(action.conversation.id);
      }
      onDone();
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={(event) => { event.preventDefault(); void apply(); }}>
      <h2 id="sapio-action-title" className="text-base font-semibold">
        {action.kind === "rename" ? "Rename conversation" : "Delete conversation?"}
      </h2>
      {action.kind === "rename" ? (
        <label className="mt-4 block text-sm text-muted">
          Title
          <input
            value={title}
            onChange={(event) => setTitle(event.target.value)}
            maxLength={160}
            required
            className="mt-1 block min-h-10 w-full rounded-lg border border-edge bg-input px-3 text-sm text-foreground outline-none focus:border-link"
          />
        </label>
      ) : (
        <p className="mt-3 text-sm leading-6 break-words text-muted">
          “{action.conversation.title}” and its messages will be permanently deleted.
        </p>
      )}
      {error && <p role="alert" className="mt-3 text-sm text-secondary">Could not update this conversation. Try again.</p>}
      <div className="mt-5 flex justify-end gap-3">
        <button type="button" onClick={onCancel} className="min-h-9 rounded-lg px-3 text-sm text-muted hover:bg-card hover:text-foreground focus-visible:outline-2 focus-visible:outline-link">
          Cancel
        </button>
        <button
          type="submit"
          disabled={busy || (action.kind === "rename" && !title.trim())}
          className="min-h-9 rounded-lg bg-link px-3 text-sm font-bold text-on-link hover:bg-link-hover focus-visible:outline-2 focus-visible:outline-link disabled:opacity-50"
        >
          {busy ? "Saving…" : action.kind === "rename" ? "Save title" : "Delete"}
        </button>
      </div>
    </form>
  );
}
