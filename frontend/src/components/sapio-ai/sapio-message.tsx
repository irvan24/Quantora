"use client";

import { Check, Copy } from "lucide-react";
import { Children, type ReactNode, useId, useState } from "react";
import Markdown from "react-markdown";
import { SparkleIcon } from "@/components/icons";
import { normalizeSapioMarkdown, sapioMarkdownOptions } from "@/lib/sapio-markdown";
import { PlatformCards } from "./platform-cards";
import { AgentThinking } from "./agent-thinking";
import { CitationSource, CitationSources } from "./citation-sources";
import { platformComponents, sapioActivityList, sapioCitations, sapioToolList } from "@/lib/sapio-sse";
import { frenchChat, type DisplayMessage } from "@/lib/sapio-state";

function textOf(node: ReactNode): string {
  return Children.toArray(node).map((child) => typeof child === "string" || typeof child === "number" ? String(child) : "").join("");
}

function numericCell(value: string) {
  return /^[\s$€£+\-−(]*\d[\d\s.,%]*\)?$/.test(value.trim());
}

export function SapioMessage({ message, streaming = false, activity, conversationId }: {
  message: DisplayMessage;
  streaming?: boolean;
  activity?: ReactNode;
  conversationId?: string | null;
}) {
  const [copyState, setCopyState] = useState<"idle" | "copied" | "failed">("idle");

  const [selected, setSelected] = useState<number>();
  const previewId = useId();

  if (message.role === "USER") {
    return (
      <article aria-label="Your message" className="flex justify-end">
        <p className={`max-w-[85%] rounded-2xl bg-surface-selected px-4 py-3 text-sm leading-6 break-words whitespace-pre-wrap sm:max-w-[76%] sm:text-[15px] ${message.pending ? "text-secondary" : "text-foreground"}`}>
          {message.content}
        </p>
      </article>
    );
  }

  const french = frenchChat(message.content, []);
  const steps = sapioActivityList(message.activity);
  const tools = sapioToolList(message.tools);
  const components = platformComponents(message.components);
  const citations = sapioCitations(message.citations);
  const preview = citations.find((item) => item.number === selected);
  return (
    <article aria-label="Sapio AI response" className="group flex min-w-0 items-start gap-3 sm:gap-4">
      <div aria-hidden="true" className="mt-0.5 grid size-8 shrink-0 place-items-center rounded-full border border-link/25 bg-card">
        <SparkleIcon />
      </div>
      <div className="min-w-0 flex-1">
        {activity ?? ((steps.length > 0 || tools.length > 0) && (
          <AgentThinking stages={steps} tools={tools} french={french} completed />
        ))}
        <div className={`sapio-markdown text-sm leading-7 break-words text-foreground sm:text-[15px] ${streaming ? "sapio-streaming" : ""}`}>
          {message.content ? <Markdown {...sapioMarkdownOptions} components={{
            a: ({ href, children }) => {
              const marker = href?.match(/^#sapio-cite-(\d+)$/);
              if (marker) {
                const citation = citations.find((item) => item.number === Number(marker[1]));
                if (!citation) return <span>{children}</span>;
                return <button type="button" aria-label={`Source ${citation.number}: ${citation.title}`}
                  aria-expanded={selected === citation.number} aria-controls={previewId}
                  title={citation.title}
                  className="mx-0.5 inline-flex min-h-6 min-w-6 items-center rounded-md bg-surface-selected px-1.5 align-baseline text-[11px] font-semibold text-link hover:bg-surface-hover focus-visible:outline-2 focus-visible:outline-link"
                  onClick={() => setSelected(selected === citation.number ? undefined : citation.number)}>
                  [{citation.number}]
                </button>;
              }
              return href
                ? <a href={href} target={href.startsWith("#") ? undefined : "_blank"} rel="noopener noreferrer">{children}</a>
                : <span>{children}</span>;
            },
            table: ({ children }) => <div className="sapio-table my-4 overflow-x-auto"><table>{children}</table></div>,
            td: ({ children }) => <td className={numericCell(textOf(children)) ? "sapio-numeric" : undefined}>{children}</td>,
            th: ({ children }) => <th className={numericCell(textOf(children)) ? "sapio-numeric" : undefined}>{children}</th>,
          }}>{normalizeSapioMarkdown(message.content)}</Markdown> : streaming ? (
            <p className="text-sm text-muted">{french ? "Préparation de la réponse…" : "Preparing the response…"}</p>
          ) : null}
        </div>
        <div id={previewId} aria-live="polite">
          {preview && <div className="mt-2 max-w-md rounded-xl bg-card px-3 py-2">
            <CitationSource citation={preview} french={french} />
          </div>}
        </div>
        {!streaming && (
          <CitationSources citations={citations} conversationId={conversationId} messageId={message.id}
            evidenceCount={message.evidenceCount} evidenceDocuments={message.evidenceDocuments} french={french} />
        )}
        {components.length > 0 && <PlatformCards components={components} />}
        {!streaming && message.content && (
          <button type="button" aria-label="Copy response" title="Copy response"
            className="mt-2 inline-flex min-h-9 items-center gap-1.5 rounded-lg px-2 text-xs text-muted hover:bg-card hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
            onClick={async () => {
              try {
                await navigator.clipboard.writeText(message.content.replace(/\[(\d+)\]\(#sapio-cite-\d+\)/g, "[$1]"));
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
