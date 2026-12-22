import { ChevronRight } from "lucide-react";
import type { SapioActivity } from "@/lib/sapio-sse";
import styles from "./agent-thinking.module.css";

/*
 * Wave variant adapted from BoardUI Agent Thinking.
 * MIT License
 * Copyright (c) 2026 Mertcan Dundar Esmergul (BoardUI)
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
const wavePhases = [0, 1, 2, 1, 2, 3, 2, 3, 4];

const labels = {
  documents: { en: "Retrieving documents", fr: "Récupération des documents" },
  web: { en: "Searching the web", fr: "Recherche sur le web" },
  financial_data: { en: "Retrieving financial data", fr: "Récupération des données financières" },
  calculation: { en: "Running calculations", fr: "Calcul en cours" },
  learning_resources: { en: "Finding learning resources", fr: "Recherche de ressources pédagogiques" },
  writing: { en: "Writing the response", fr: "Rédaction de la réponse" },
} satisfies Record<SapioActivity, { en: string; fr: string }>;

export function AgentThinking({ stages, french, completed = false }: {
  stages: SapioActivity[];
  french: boolean;
  completed?: boolean;
}) {
  const language = french ? "fr" : "en";
  const preparation = french ? "Préparation de la demande" : "Preparing the request";
  const steps = stages.length ? stages.map((stage) => labels[stage][language]) : [preparation];

  if (completed) {
    return (
      <details className="group/thinking mb-3">
        <summary className="flex min-h-9 w-fit cursor-pointer list-none items-center gap-1.5 rounded-md pr-2 text-sm text-secondary hover:text-foreground focus-visible:outline-2 focus-visible:outline-link [&::-webkit-details-marker]:hidden">
          <ChevronRight aria-hidden="true" size={14} className="group-open/thinking:rotate-90 motion-safe:transition-transform" />
          Thinking
        </summary>
        <ThinkingSteps steps={steps} french={french} />
      </details>
    );
  }

  return (
    <div className="mb-3">
      <div className="flex min-h-9 items-center gap-2.5 text-sm text-secondary">
        <span aria-hidden="true" className="grid shrink-0 grid-cols-3 gap-0.5 text-link">
          {wavePhases.map((phase, index) => (
            <span key={index} className={styles.dot} style={{ animationDelay: `${phase * 120}ms` }} />
          ))}
        </span>
        <span className={styles.label}>Thinking</span>
      </div>
      <p role="status" lang={language} className="sr-only">{steps.at(-1)}</p>
      <ThinkingSteps steps={steps} french={french} live />
    </div>
  );
}

function ThinkingSteps({ steps, french, live = false }: { steps: string[]; french: boolean; live?: boolean }) {
  return (
    <ol lang={french ? "fr" : "en"} aria-label={french ? "Étapes de la réponse" : "Response steps"} className="grid gap-1">
      {steps.map((label, index) => {
        const current = live && index === steps.length - 1;
        return (
          <li key={index} aria-current={current ? "step" : undefined}
            className={`flex min-w-0 items-start gap-2 text-xs leading-5 ${current ? "text-secondary" : "text-muted"}`}>
            <span aria-hidden="true" className={`ml-1 mt-2 size-1 shrink-0 rounded-full ${current ? "bg-link" : "bg-current"}`} />
            {label}
          </li>
        );
      })}
    </ol>
  );
}
