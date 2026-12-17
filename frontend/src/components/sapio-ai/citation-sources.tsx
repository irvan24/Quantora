import { ArrowUpRight } from "lucide-react";
import { safeCitationUrl, type SapioCitation } from "@/lib/sapio-sse";

const typeLabels: Record<string, string> = {
  indexed_document: "Indexed document",
  financial_data: "Financial data provider",
  sec_filing_document: "Regulatory filing",
  sec_filing_attachment: "Filing attachment",
  web_publication: "Institutional publication",
};

export function CitationSource({ citation }: { citation: SapioCitation }) {
  const url = safeCitationUrl(citation.url);
  return (
    <div className="min-w-0 break-words py-1 text-xs text-muted">
      <p className="font-semibold text-foreground">[{citation.number}] {citation.title}</p>
      <p>{[citation.sourceName, typeLabels[citation.type], citation.originalPublisher].filter(Boolean).join(" · ")}</p>
      {citation.publicationDate && <p>Published <time>{citation.publicationDate}</time></p>}
      {citation.retrievedAt && <p>Retrieved <time dateTime={citation.retrievedAt}>{citation.retrievedAt.slice(0, 10)}</time></p>}
      {citation.observations?.map((row, index) => (
        <div key={index} className="mt-1">
          <p>{[row.symbol, row.metric?.replaceAll("_", " "), row.reportingPeriod, row.currency, row.unit]
            .filter(Boolean).join(" · ")}</p>
          {row.observationDate && <p>Period end <time>{row.observationDate}</time></p>}
          {row.methodology && <p>{row.methodology}</p>}
          {row.filings?.map((filing) => (
            <p key={`${filing.accession}:${filing.concept}:${filing.periodEnd}`}>
              {filing.form} · {filing.taxonomy}:{filing.concept} · CIK {filing.cik} · Filed <time>{filing.filingDate}</time>
              {" · "}<a href={filing.url} target="_blank" rel="noopener noreferrer" className="text-link hover:underline">
                {filing.accession}
              </a>
            </p>
          ))}
        </div>
      ))}
      {citation.passages && (
        <ul className="mt-1 space-y-1">
          {citation.passages.map((passage) => (
            <li key={passage.evidenceId} data-evidence-id={passage.evidenceId}>
              <p>{[passage.section, passage.page !== undefined ? `Page ${passage.page}` : null]
                .filter(Boolean).join(" · ") || "Passage"}</p>
              <p title={`Chunk ${passage.chunkId} · Version ${passage.documentVersion}`}>
                Version {passage.documentVersion.slice(0, 12)} · Passage {passage.chunkId.slice(0, 12)}
              </p>
            </li>
          ))}
        </ul>
      )}
      {url && <a className="mt-1 inline-flex min-h-8 items-center gap-1 text-link hover:underline"
        href={url} target="_blank" rel="noopener noreferrer">
        Open source <ArrowUpRight size={12} aria-hidden="true" />
      </a>}
    </div>
  );
}

export function CitationSources({ citations }: { citations: SapioCitation[] }) {
  if (!citations.length) return null;
  return (
    <details className="mt-3 rounded-xl border border-edge px-3 py-2">
      <summary className="cursor-pointer rounded text-xs font-semibold text-foreground focus-visible:outline-2 focus-visible:outline-link">
        Sources ({citations.length})
      </summary>
      <ol className="mt-2 space-y-2">
        {citations.map((citation) => <li key={citation.number}><CitationSource citation={citation} /></li>)}
      </ol>
    </details>
  );
}
