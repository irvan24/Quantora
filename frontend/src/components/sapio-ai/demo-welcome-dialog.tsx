"use client";

import { X } from "lucide-react";
import { useEffect, useRef } from "react";
import { SparkleIcon } from "@/components/icons";
import { Button } from "@/components/ui/button";
import {
  dismissDemoWelcome,
  hasDismissedDemoWelcome,
  OPEN_DEMO_WELCOME_EVENT,
} from "@/lib/demo-welcome";

const capabilities = [
  "Financial analysis and company comparisons.",
  "SEC filings and annual reports.",
  "Financial news and market research.",
  "Investment concepts and financial education.",
];

export const DEMO_WELCOME_PROMPTS = [
  "What are the main risks in Nike's latest 10-K?",
  "Compare Apple and Microsoft's profitability.",
  "What is an ETF?",
] as const;

export function DemoWelcomeDialog({
  onClosed,
}: {
  onClosed: (prompt: string | null) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const pendingPrompt = useRef<string | null>(null);
  const onClosedRef = useRef(onClosed);

  useEffect(() => {
    onClosedRef.current = onClosed;
  }, [onClosed]);

  function close() {
    dialog.current?.close();
  }

  useEffect(() => {
    function show() {
      pendingPrompt.current = null;
      if (dialog.current && !dialog.current.open) dialog.current.showModal();
      const scroller = dialog.current?.querySelector<HTMLElement>("[data-welcome-scroll]");
      if (scroller) scroller.scrollTop = 0;
      dialog.current?.querySelector<HTMLButtonElement>("[data-welcome-start]")?.focus({ preventScroll: true });
    }
    if (!hasDismissedDemoWelcome()) show();
    window.addEventListener(OPEN_DEMO_WELCOME_EVENT, show);
    return () => window.removeEventListener(OPEN_DEMO_WELCOME_EVENT, show);
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby="sapio-demo-welcome-title"
      aria-describedby="sapio-demo-welcome-description"
      onCancel={(event) => {
        event.preventDefault();
        close();
      }}
      onKeyDown={(event) => {
        if (event.key === "Escape") {
          event.preventDefault();
          close();
        }
      }}
      onClose={() => {
        dismissDemoWelcome();
        const prompt = pendingPrompt.current;
        pendingPrompt.current = null;
        onClosedRef.current(prompt);
      }}
      className="sapio-welcome-dialog m-auto max-h-[min(42rem,calc(100dvh-2rem))] w-[min(calc(100%-2rem),34rem)] overflow-hidden rounded-2xl border border-edge bg-card p-0 text-foreground backdrop:bg-black/60"
    >
      <div className="flex max-h-[min(42rem,calc(100dvh-2rem))] flex-col">
        <div data-welcome-scroll="" className="relative min-h-0 flex-1 overflow-y-auto px-5 pt-5 pb-5 sm:px-8 sm:pt-7">
          <button
            type="button"
            onClick={close}
            aria-label="Close welcome"
            className="absolute top-3.5 right-3.5 grid size-9 place-items-center rounded-lg text-muted hover:bg-surface-hover hover:text-foreground focus-visible:outline-2 focus-visible:outline-link sm:top-5 sm:right-5"
          >
            <X size={18} aria-hidden="true" />
          </button>

          <div aria-hidden="true" className="grid size-10 place-items-center rounded-full border border-link/25 bg-workspace">
            <SparkleIcon />
          </div>

          <h2 id="sapio-demo-welcome-title" className="mt-5 pr-10 text-[1.45rem] leading-tight font-semibold tracking-[-0.04em] sm:text-[1.65rem]">
            Welcome to Sapio AI
          </h2>
          <p id="sapio-demo-welcome-description" className="mt-3 text-sm leading-6 text-secondary sm:text-[15px] sm:leading-7">
            Sapio AI is an AI-powered financial research assistant designed to make financial information easier to explore and understand.
          </p>

          <section className="mt-7" aria-labelledby="sapio-demo-explore-title">
            <h3 id="sapio-demo-explore-title" className="text-[11px] font-semibold tracking-wide text-muted">
              What you can explore
            </h3>
            <ul className="mt-3 space-y-2 text-sm leading-6 text-secondary">
              {capabilities.map((item) => (
                <li key={item} className="flex gap-2.5">
                  <span aria-hidden="true" className="mt-2 size-1 shrink-0 rounded-full bg-link/70" />
                  <span>{item}</span>
                </li>
              ))}
            </ul>
          </section>

          <section className="mt-7" aria-labelledby="sapio-demo-prompts-title">
            <h3 id="sapio-demo-prompts-title" className="text-[11px] font-semibold tracking-wide text-muted">
              Try asking
            </h3>
            <ul className="mt-3 flex flex-col gap-2">
              {DEMO_WELCOME_PROMPTS.map((prompt) => (
                <li key={prompt}>
                  <button
                    type="button"
                    onClick={() => {
                      pendingPrompt.current = prompt;
                      close();
                    }}
                    className="w-full rounded-xl border border-edge bg-workspace px-3.5 py-2.5 text-left text-sm leading-6 text-foreground hover:bg-surface-hover focus-visible:outline-2 focus-visible:outline-link"
                  >
                    {prompt}
                  </button>
                </li>
              ))}
            </ul>
          </section>

          <section className="mt-7" aria-labelledby="sapio-demo-about-title">
            <h3 id="sapio-demo-about-title" className="text-[11px] font-semibold tracking-wide text-muted">
              About this demo
            </h3>
            <p className="mt-3 text-sm leading-6 text-muted">
              This is an experimental public demo. Some features may be limited, and AI-generated responses may contain inaccuracies. Sapio AI does not provide personalized investment advice.
            </p>
          </section>
        </div>

        <div className="shrink-0 border-t border-hairline px-5 py-4 sm:px-8">
          <Button
            data-welcome-start=""
            variant="primary"
            onClick={close}
            className="min-h-11 w-full px-4 text-sm sm:w-auto sm:min-w-40"
          >
            Start exploring
          </Button>
        </div>
      </div>
    </dialog>
  );
}
