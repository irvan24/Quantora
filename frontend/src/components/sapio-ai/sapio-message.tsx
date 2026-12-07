"use client";

import { Check, Copy } from "lucide-react";
import { useState } from "react";
import Markdown from "react-markdown";
import { SparkleIcon } from "@/components/icons";
import { sapioMarkdownOptions } from "@/lib/sapio-markdown";
import type { DisplayMessage } from "@/lib/sapio-state";

export function SapioMessage({ message, streaming = false }: { message: DisplayMessage; streaming?: boolean }) {
  const [copyState, setCopyState] = useState<"idle" | "copied" | "failed">("idle");

  if (message.role === "USER") {
    return (
      <article aria-label="Your message" className="flex justify-end">
        <p className={`max-w-[85%] rounded-2xl bg-[#171A1F] px-4 py-3 text-sm leading-6 break-words whitespace-pre-wrap sm:max-w-[76%] sm:text-[15px] ${message.pending ? "text-secondary" : "text-foreground"}`}>
          {message.content}
        </p>
      </article>
    );
  }

  return (
    <article aria-label="Sapio AI response" className="group flex min-w-0 items-start gap-3 sm:gap-4">
      <div aria-hidden="true" className="mt-0.5 grid size-8 shrink-0 place-items-center rounded-full border border-link/25 bg-card">
        <SparkleIcon />
      </div>
      <div className="min-w-0 flex-1">
        <div className="sapio-markdown text-sm leading-7 break-words text-foreground sm:text-[15px]">
          <Markdown {...sapioMarkdownOptions} components={{
            a: ({ href, children }) => href
              ? <a href={href} target={href.startsWith("#") ? undefined : "_blank"} rel="noopener noreferrer">{children}</a>
              : <span>{children}</span>,
            table: ({ children }) => <div className="my-4 overflow-x-auto"><table>{children}</table></div>,
          }}>{message.content}</Markdown>
        </div>
        {!streaming && (
          <button type="button" aria-label="Copy response" title="Copy response"
            className="mt-2 inline-flex min-h-9 items-center gap-1.5 rounded-lg px-2 text-xs text-muted hover:bg-card hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
            onClick={async () => {
              try {
                await navigator.clipboard.writeText(message.content);
                setCopyState("copied");
              } catch {
                setCopyState("failed");
              }
            }}>
            {copyState === "copied" ? <Check size={14} aria-hidden="true" /> : <Copy size={14} aria-hidden="true" />}
            <span aria-live="polite">{copyState === "copied" ? "Copied" : copyState === "failed" ? "Could not copy" : "Copy"}</span>
          </button>
        )}
      </div>
    </article>
  );
}
