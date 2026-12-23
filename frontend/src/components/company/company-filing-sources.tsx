import { ArrowUpRight } from "lucide-react";
import { type FilingEvidenceByMetric } from "@/lib/instruments";

export function CompanyFilingSources({ periods }: { periods: (FilingEvidenceByMetric | undefined)[] }) {
  const filings = new Map<string, { form: string; filed: string; url: string }>();
  for (const period of periods) {
    for (const sources of Object.values(period ?? {})) {
      for (const { accession, form, filed, url } of sources) {
        if (url && /^https:\/\/www\.sec\.gov\/Archives\/edgar\/data\/[0-9]+\/[0-9]+\/[\w.-]+$/.test(url)) {
          filings.set(accession, { form, filed, url });
        }
      }
    }
  }
  if (!filings.size) return null;
  return (
    <details className="rounded-xl bg-card px-4 py-3 text-sm">
      <summary className="w-fit cursor-pointer rounded-sm font-semibold text-link hover:text-link-hover focus-visible:outline-2 focus-visible:outline-offset-2">
        SEC filing sources
      </summary>
      <p className="mt-2 text-muted">The displayed periods use reported figures and calculations based on those figures.</p>
      <ul className="mt-2 grid gap-2">
        {[...filings].sort((a, b) => b[1].filed.localeCompare(a[1].filed)).map(([accession, filing]) => (
          <li key={accession}>
            <a href={filing.url} target="_blank" rel="noopener noreferrer"
              className="inline-flex items-center gap-1.5 rounded-sm text-link hover:text-link-hover focus-visible:outline-2 focus-visible:outline-offset-2">
              SEC {filing.form} · {filing.filed}
              <span className="sr-only"> · accession {accession} (opens in a new tab)</span>
              <ArrowUpRight size={14} aria-hidden="true" />
            </a>
          </li>
        ))}
      </ul>
    </details>
  );
}
