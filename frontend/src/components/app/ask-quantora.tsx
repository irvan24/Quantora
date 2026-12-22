"use client";

import { usePathname, useRouter } from "next/navigation";
import { useState } from "react";
import { useAuth } from "@/components/auth/auth-provider";
import { platformContextFor, stagePlatformQuestion } from "@/lib/sapio-platform";
import { ArrowRight, X } from "lucide-react";
import { SparkleIcon } from "@/components/icons";

const prompts = [
  "What is an investment thesis?",
  "Where should a beginner start?",
  "What can you do?",
];

export function AskQuantora({ open, onClose }: { open: boolean; onClose: () => void }) {
  const pathname = usePathname();
  const router = useRouter();
  const { user } = useAuth();
  const [draft, setDraft] = useState("");
  function openChat(question: string) {
    if (user) stagePlatformQuestion(user.id, question.trim(), platformContextFor(pathname));
    setDraft("");
    onClose();
    router.push("/sapio-ai");
  }
  if (!open) {
    return null;
  }

  return (
    <div className="fixed right-6 bottom-6 z-40 w-[min(380px,calc(100vw-32px))] rounded-[14px] bg-surface-selected p-[18px] shadow-[0_18px_44px_rgba(0,0,0,.5)] sapio-light:shadow-sm">
      <div className="flex items-center gap-2.5">
        <SparkleIcon />
        <span className="text-[13.5px] font-semibold text-foreground">Ask Quantora</span>
        <button
          type="button"
          onClick={onClose}
          className="ml-auto text-base leading-none text-dim hover:text-foreground"
          aria-label="Close"
        >
          <X size={14} strokeWidth={1.8} aria-hidden="true" />
        </button>
      </div>
      <div className="mt-3.5 flex flex-col gap-2">
        {prompts.map((prompt) => (
          <button
            key={prompt}
            type="button"
            onClick={() => openChat(prompt)}
            className="rounded-[9px] bg-surface-strong px-3 py-2.5 text-left text-[13.5px] text-foreground hover:bg-surface-hover hover:text-foreground"
          >
            {prompt}
          </button>
        ))}
      </div>
      <form className="mt-3.5 flex h-10 items-center gap-2.5 rounded-[10px] bg-surface-inset px-3" onSubmit={(event) => { event.preventDefault(); openChat(draft); }}>
        <input
          type="text"
          aria-label="Question for Sapio AI"
          value={draft}
          maxLength={8000}
          onChange={(event) => setDraft(event.target.value)}
          placeholder="Ask anything — nothing is too basic"
          className="flex-1 bg-transparent text-[13.5px] text-foreground outline-none placeholder:text-dim"
        />
        <button type="submit" aria-label="Open in Sapio AI"><ArrowRight size={15} strokeWidth={1.9} color="var(--sapio-link)" aria-hidden="true" /></button>
      </form>
    </div>
  );
}
