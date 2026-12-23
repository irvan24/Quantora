"use client";

import { Check, ChevronRight, CircleAlert } from "lucide-react";
import { useState } from "react";
import type { SapioActivity, SapioTool } from "@/lib/sapio-sse";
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
 *
 * Chain of Thought layout adapted from the shadcn.io Trace pattern:
 * a collapsible summary of the operations actually performed.
 */
const wavePhases = [0, 1, 2, 1, 2, 3, 2, 3, 4];

const activityLabels = {
  documents: { en: "Retrieved documents", fr: "Documents consultés", liveEn: "Retrieving documents", liveFr: "Récupération des documents" },
  web: { en: "Searched the web", fr: "Recherche web effectuée", liveEn: "Searching the web", liveFr: "Recherche sur le web" },
  financial_data: { en: "Retrieved financial data", fr: "Données financières lues", liveEn: "Retrieving financial data", liveFr: "Récupération des données financières" },
  calculation: { en: "Ran calculations", fr: "Calculs effectués", liveEn: "Running calculations", liveFr: "Calcul en cours" },
  learning_resources: { en: "Found learning resources", fr: "Ressources pédagogiques trouvées", liveEn: "Finding learning resources", liveFr: "Recherche de ressources pédagogiques" },
  writing: { en: "Wrote the response", fr: "Réponse rédigée", liveEn: "Writing the response", liveFr: "Rédaction de la réponse" },
} satisfies Record<SapioActivity, { en: string; fr: string; liveEn: string; liveFr: string }>;

const toolLabels = {
  inspect_filing: { en: "Read a regulatory filing", fr: "Lecture d’un dépôt réglementaire", liveEn: "Reading a regulatory filing", liveFr: "Lecture d’un dépôt réglementaire" },
  search_documents: { en: "Searched indexed documents", fr: "Recherche dans les documents indexés", liveEn: "Searching indexed documents", liveFr: "Recherche dans les documents indexés" },
  search_company: { en: "Identified the company", fr: "Identification de la société", liveEn: "Identifying the company", liveFr: "Identification de la société" },
  get_company_profile: { en: "Read the company profile", fr: "Lecture du profil de la société", liveEn: "Reading the company profile", liveFr: "Lecture du profil de la société" },
  get_financial_statements: { en: "Read financial statements", fr: "Lecture des états financiers", liveEn: "Reading financial statements", liveFr: "Lecture des états financiers" },
  inspect_fiscal_years: { en: "Compared fiscal years", fr: "Comparaison des exercices", liveEn: "Comparing fiscal years", liveFr: "Comparaison des exercices" },
  inspect_business: { en: "Read business excerpts", fr: "Lecture d’extraits d’activité", liveEn: "Reading business excerpts", liveFr: "Lecture d’extraits d’activité" },
  search_learn: { en: "Searched learning resources", fr: "Recherche de ressources pédagogiques", liveEn: "Searching learning resources", liveFr: "Recherche de ressources pédagogiques" },
  read_learn: { en: "Read a learning resource", fr: "Lecture d’une ressource pédagogique", liveEn: "Reading a learning resource", liveFr: "Lecture d’une ressource pédagogique" },
  show_learn_resources: { en: "Selected learning cards", fr: "Sélection de cartes pédagogiques", liveEn: "Selecting learning cards", liveFr: "Sélection de cartes pédagogiques" },
  web_search: { en: "Searched public sources", fr: "Recherche de sources publiques", liveEn: "Searching public sources", liveFr: "Recherche de sources publiques" },
  web_extract: { en: "Read a public source", fr: "Lecture d’une source publique", liveEn: "Reading a public source", liveFr: "Lecture d’une source publique" },
  calculate_percentage_growth: { en: "Calculated percentage growth", fr: "Calcul de croissance en pourcentage", liveEn: "Calculating percentage growth", liveFr: "Calcul de croissance en pourcentage" },
  calculate_percentage_change: { en: "Calculated percentage change", fr: "Calcul de variation en pourcentage", liveEn: "Calculating percentage change", liveFr: "Calcul de variation en pourcentage" },
  calculate_compound_growth: { en: "Calculated compound growth", fr: "Calcul de croissance composée", liveEn: "Calculating compound growth", liveFr: "Calcul de croissance composée" },
  calculate_cagr: { en: "Calculated CAGR", fr: "Calcul du TCAC", liveEn: "Calculating CAGR", liveFr: "Calcul du TCAC" },
  calculate_roi: { en: "Calculated ROI", fr: "Calcul du ROI", liveEn: "Calculating ROI", liveFr: "Calcul du ROI" },
  calculate_difference: { en: "Calculated a difference", fr: "Calcul d’un écart", liveEn: "Calculating a difference", liveFr: "Calcul d’un écart" },
} satisfies Record<SapioTool["name"], { en: string; fr: string; liveEn: string; liveFr: string }>;

type Step = { key: string; label: string; status: "running" | "ok" | "error" | "pending" };

export function AgentThinking({ stages, tools = [], french, completed = false, answering = false }: {
  stages: SapioActivity[];
  tools?: SapioTool[];
  french: boolean;
  completed?: boolean;
  answering?: boolean;
}) {
  const language = french ? "fr" : "en";
  const running = !completed && !answering;
  const [open, setOpen] = useState<boolean>();
  const expanded = open ?? running;
  const steps = executionSteps(stages, tools, french, completed, answering);
  const failed = steps.filter((step) => step.status === "error").length;
  const summary = summaryLabel(steps.length, failed, french, running, answering, completed);

  if (!steps.length && completed) return null;

  return (
    <div className="mb-3">
      <button type="button" aria-expanded={expanded}
        className="flex min-h-9 w-fit max-w-full items-center gap-1.5 rounded-md pr-2 text-left text-sm text-secondary hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
        onClick={() => setOpen(!expanded)}>
        {running ? <Wave /> : failed > 0
          ? <CircleAlert size={14} className="shrink-0 text-danger-text" aria-hidden="true" />
          : <ChevronRight aria-hidden="true" size={14} className={`shrink-0 motion-safe:transition-transform ${expanded ? "rotate-90" : ""}`} />}
        <span className={running ? styles.label : undefined} lang={language}>{summary}</span>
      </button>
      <p role="status" lang={language} className="sr-only">{steps.at(-1)?.label ?? summary}</p>
      {expanded && steps.length > 0 && (
        <ol lang={language} aria-label={french ? "Étapes d’exécution" : "Execution steps"}
          className="mt-1 grid gap-1 border-l border-hairline pl-3">
          {steps.map((step) => (
            <li key={step.key} aria-current={step.status === "running" ? "step" : undefined}
              className={`flex min-w-0 items-start gap-2 text-xs leading-5 ${step.status === "error" ? "text-danger-text" : step.status === "running" ? "text-secondary" : "text-muted"}`}>
              <StepMark status={step.status} />
              <span className={step.status === "running" ? styles.label : undefined}>{step.label}</span>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}

function executionSteps(stages: SapioActivity[], tools: SapioTool[], french: boolean, completed: boolean, answering: boolean): Step[] {
  const language = french ? "fr" : "en";
  if (tools.length) {
    const steps: Step[] = tools.map((tool, index) => {
      const labels = toolLabels[tool.name];
      const live = tool.status === "running";
      const label = live ? (french ? labels.liveFr : labels.liveEn) : tool.status === "error"
        ? (french ? `Échec : ${labels.fr.charAt(0).toLowerCase()}${labels.fr.slice(1)}` : `Failed to ${labels.en.charAt(0).toLowerCase()}${labels.en.slice(1)}`)
        : labels[language];
      return { key: `${tool.name}-${index}`, label, status: tool.status };
    });
    if ((answering || completed) && stages.includes("writing")) {
      const writing = activityLabels.writing;
      steps.push({
        key: "writing",
        label: answering && !completed ? (french ? writing.liveFr : writing.liveEn) : writing[language],
        status: answering && !completed ? "running" : "ok",
      });
    }
    return steps;
  }
  if (!stages.length) {
    return completed ? [] : [{
      key: "prepare",
      label: french ? "Préparation de la demande" : "Preparing the request",
      status: "running",
    }];
  }
  return stages.map((stage, index) => {
    const labels = activityLabels[stage];
    const current = !completed && index === stages.length - 1;
    return {
      key: `${stage}-${index}`,
      label: current ? (french ? labels.liveFr : labels.liveEn) : labels[language],
      status: current ? "running" : "ok",
    };
  });
}

function summaryLabel(count: number, failed: number, french: boolean, running: boolean, answering: boolean, completed: boolean) {
  if (running) return french ? "Consultation en cours" : "Researching";
  if (answering && !completed) return french ? "Rédaction de la réponse" : "Writing the response";
  if (!count) return french ? "Étapes d’exécution" : "Execution steps";
  const steps = french ? `${count} étape${count > 1 ? "s" : ""}` : `${count} step${count === 1 ? "" : "s"}`;
  if (failed) return french ? `Consulté en ${steps}, ${failed} échec${failed > 1 ? "s" : ""}` : `Researched in ${steps}, ${failed} failed`;
  return french ? `Consulté en ${steps}` : `Researched in ${steps}`;
}

function Wave() {
  return (
    <span aria-hidden="true" className="grid shrink-0 grid-cols-3 gap-0.5 text-link">
      {wavePhases.map((phase, index) => (
        <span key={index} className={styles.dot} style={{ animationDelay: `${phase * 120}ms` }} />
      ))}
    </span>
  );
}

function StepMark({ status }: { status: Step["status"] }) {
  if (status === "ok") return <Check size={12} className="mt-1 shrink-0 text-success" aria-hidden="true" />;
  if (status === "error") return <CircleAlert size={12} className="mt-1 shrink-0" aria-hidden="true" />;
  return <span aria-hidden="true" className={`mt-2 size-1 shrink-0 rounded-full ${status === "running" ? "bg-link" : "bg-current"}`} />;
}
