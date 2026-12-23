"use client";

import { ArrowUpRight, ChevronRight } from "lucide-react";
import { useEffect, useState } from "react";
import { getMessageEvidence, type MessageEvidence } from "@/lib/sapio-api";
import { safeCitationUrl, type SapioCitation } from "@/lib/sapio-sse";

const typeLabels: Record<string, { en: string; fr: string }> = {
  indexed_document: { en: "Indexed document", fr: "Document indexé" },
  financial_data: { en: "Financial data", fr: "Données financières" },
  sec_filing_document: { en: "Regulatory filing", fr: "Dépôt réglementaire" },
  sec_filing_attachment: { en: "Filing attachment", fr: "Annexe de dépôt" },
  web_publication: { en: "Public source", fr: "Source publique" },
};

const roleLabels: Record<string, { en: string; fr: string }> = {
  cited: { en: "Cited", fr: "Cité" },
  in_context: { en: "Used in analysis", fr: "Utilisé dans l’analyse" },
  retrieved: { en: "Retrieved", fr: "Consulté" },
};

export function CitationSource({ citation, passages = [], french = false }: {
  citation: SapioCitation;
  passages?: MessageEvidence[];
  french?: boolean;
}) {
  const url = safeCitationUrl(citation.url);
  const related = passages.filter((item) => item.citationNumber === citation.number
    || (!item.citationNumber && item.title === citation.title));
  const type = typeLabels[citation.type];
  return (
    <div className="min-w-0 break-words py-1 text-xs text-muted">
      <p className="font-semibold text-foreground">[{citation.number}] {citation.title}</p>
      <p>{[citation.sourceName, type ? (french ? type.fr : type.en) : citation.type, citation.originalPublisher].filter(Boolean).join(" · ")}</p>
      {citation.publicationDate && <p>{french ? "Publié le" : "Published"} <time>{citation.publicationDate}</time></p>}
      {citation.retrievedAt && <p>{french ? "Consulté le" : "Retrieved"} <time dateTime={citation.retrievedAt}>{citation.retrievedAt.slice(0, 10)}</time></p>}
      {citation.observations?.map((row, index) => (
        <div key={index} className="mt-1">
          <p>{[row.symbol, row.metric?.replaceAll("_", " "), row.reportingPeriod, row.currency, row.unit]
            .filter(Boolean).join(" · ")}</p>
          {row.observationDate && <p>{french ? "Fin de période" : "Period end"} <time>{row.observationDate}</time></p>}
          {row.methodology && <p>{row.methodology}</p>}
          {row.filings?.map((filing) => (
            <p key={`${filing.accession}:${filing.concept}:${filing.periodEnd}`}>
              {filing.form} · {filing.taxonomy}:{filing.concept} · CIK {filing.cik} · {french ? "Déposé le" : "Filed"} <time>{filing.filingDate}</time>
              {" · "}<a href={filing.url} target="_blank" rel="noopener noreferrer" className="text-link hover:underline">
                {filing.accession}
                <span className="sr-only">{french ? " (ouvre un nouvel onglet)" : " (opens in a new tab)"}</span>
              </a>
            </p>
          ))}
        </div>
      ))}
      {citation.passages && related.length === 0 && (
        <ul className="mt-1 space-y-1">
          {citation.passages.map((passage) => (
            <li key={passage.evidenceId} data-evidence-id={passage.evidenceId}>
              <p>{[passage.section, passage.page !== undefined ? `${french ? "Page" : "Page"} ${passage.page}` : null]
                .filter(Boolean).join(" · ") || (french ? "Passage" : "Passage")}</p>
            </li>
          ))}
        </ul>
      )}
      {related.map((item) => <EvidencePassage key={item.evidenceId} item={item} french={french} />)}
      {url && <a className="mt-1 inline-flex min-h-8 items-center gap-1 text-link hover:underline"
        href={url} target="_blank" rel="noopener noreferrer">
        {french ? "Ouvrir la source" : "Open source"} <ArrowUpRight size={12} aria-hidden="true" />
        <span className="sr-only">{french ? " (ouvre un nouvel onglet)" : " (opens in a new tab)"}</span>
      </a>}
    </div>
  );
}

function EvidencePassage({ item, french }: { item: MessageEvidence; french: boolean }) {
  const url = safeCitationUrl(item.url);
  const role = roleLabels[item.role];
  return (
    <div className="mt-2 space-y-1" data-evidence-id={item.evidenceId}>
      <p>{[item.company, item.ticker, item.section, item.page != null ? `Page ${item.page}` : null, item.fiscalPeriod]
        .filter(Boolean).join(" · ")}</p>
      <p>{[role ? (french ? role.fr : role.en) : item.role, item.sourceName].filter(Boolean).join(" · ")}</p>
      {item.relevance && <p>{item.relevance}</p>}
      {item.snapshot ? (
        <blockquote className="border-l-2 border-edge pl-3 whitespace-pre-wrap text-foreground">{item.snapshot}</blockquote>
      ) : (
        <p>{french ? "Le passage original est référencé, sans extrait stocké." : "Original passage is referenced, not stored."}</p>
      )}
      {url && <a className="inline-flex min-h-8 items-center gap-1 text-link hover:underline"
        href={url} target="_blank" rel="noopener noreferrer">
        {french ? "Ouvrir l’original" : "Open original"} <ArrowUpRight size={12} aria-hidden="true" />
        <span className="sr-only">{french ? " (ouvre un nouvel onglet)" : " (opens in a new tab)"}</span>
      </a>}
    </div>
  );
}

export function CitationSources({ citations, conversationId, messageId, evidenceCount, evidenceDocuments, french = false }: {
  citations: SapioCitation[];
  conversationId?: string | null;
  messageId?: string;
  evidenceCount?: number;
  evidenceDocuments?: number;
  french?: boolean;
}) {
  const [open, setOpen] = useState(false);
  const [passages, setPassages] = useState<MessageEvidence[]>();
  const [problem, setProblem] = useState(false);
  const documents = evidenceDocuments ?? new Set(citations.map((item) => item.documentIdentifier ?? item.url ?? item.title)).size;
  const count = evidenceCount ?? passages?.length ?? citations.reduce((sum, item) => sum + (item.passages?.length ?? 1), 0);
  useEffect(() => {
    if (!open || passages || !conversationId || !messageId || messageId === "stream") return;
    const controller = new AbortController();
    getMessageEvidence(conversationId, messageId, controller.signal)
      .then((items) => setPassages(items.filter((item) => item.role === "cited" || item.role === "in_context")))
      .catch(() => setProblem(true));
    return () => controller.abort();
  }, [open, passages, conversationId, messageId]);
  if (!citations.length && !evidenceCount) return null;
  const sourceWord = documents === 1 ? (french ? "source" : "source") : (french ? "sources" : "sources");
  const passageWord = count === 1 ? (french ? "passage" : "passage") : (french ? "passages" : "passages");
  return (
    <div className="mt-3">
      <button type="button" aria-expanded={open}
        className="flex min-h-9 w-fit max-w-full items-center gap-1.5 rounded-md pr-2 text-left text-xs font-medium text-secondary hover:text-foreground focus-visible:outline-2 focus-visible:outline-link"
        onClick={() => setOpen((value) => !value)}>
        <ChevronRight aria-hidden="true" size={14} className={`shrink-0 motion-safe:transition-transform ${open ? "rotate-90" : ""}`} />
        {french ? `${documents} ${sourceWord} · ${count} ${passageWord}` : `${documents} ${sourceWord} · ${count} ${passageWord}`}
      </button>
      {open && (
        <div className="mt-1 border-l border-hairline pl-3">
          <ol className="space-y-2">
            {citations.map((citation) => (
              <li key={citation.number}>
                <CitationSource citation={citation} passages={passages ?? []} french={french} />
              </li>
            ))}
          </ol>
          {passages?.filter((item) => item.role === "in_context" && !item.citationNumber).map((item) => (
            <EvidencePassage key={item.evidenceId} item={item} french={french} />
          ))}
          {problem && <p className="mt-2 text-xs text-muted">{french ? "Les preuves n’ont pas pu être chargées." : "Evidence could not be loaded."}</p>}
        </div>
      )}
    </div>
  );
}
