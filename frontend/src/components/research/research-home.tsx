import Link from "next/link";
import { ArrowUpRight } from "lucide-react";
import { InstrumentSearch } from "@/components/app/instrument-search";
import { ResearchResume } from "./research-resume";
import { researchSections } from "./research-sections";

export function ResearchHome() {
  return (
    <>
      <section aria-labelledby="research-intro" className="flex flex-col items-center px-1 pt-3 pb-2 text-center sm:pt-8 sm:pb-4">
        <h1 id="research-intro" className="text-[30px] leading-tight font-semibold tracking-tight sm:text-[40px]">
          What are you curious about?
        </h1>
        <p className="mt-2 text-sm text-muted sm:text-base">Explore economies, industries and businesses.</p>
        <div className="mt-6 flex w-full max-w-[600px] justify-center">
          <InstrumentSearch variant="hero" placeholder="Search a company or ticker" />
        </div>
      </section>

      <section aria-label="Explore Research" className="grid gap-3 sm:grid-cols-3">
        {researchSections.map(({ href, label, description, icon: Icon }) => (
          <Link
            key={href}
            href={href}
            className="group relative flex min-h-24 items-center gap-4 rounded-2xl bg-card p-4 hover:bg-surface-hover motion-safe:transition-colors sm:min-h-42 sm:flex-col sm:items-start sm:p-6"
          >
            <div className="shrink-0">
              <span className="grid size-10 place-items-center rounded-xl bg-surface-raised text-link">
                <Icon size={20} strokeWidth={1.65} aria-hidden="true" />
              </span>
            </div>
            <div className="pr-5">
              <h2 className="text-lg sm:text-xl font-semibold tracking-tight">{label}</h2>
              <p className="mt-0.5 text-sm text-muted">{description}</p>
            </div>
            <ArrowUpRight size={17} className="absolute top-5 right-5 text-dim group-hover:text-link motion-safe:transition-colors sm:top-6 sm:right-6" aria-hidden="true" />
          </Link>
        ))}
      </section>
      <ResearchResume />
      <section aria-labelledby="research-learn" className="flex flex-wrap items-baseline gap-x-5 gap-y-2 text-sm">
        <h2 id="research-learn" className="font-semibold">Learn the basics</h2>
        <Link href="/learn/FINANCIAL_STATEMENTS" className="rounded-sm text-link hover:text-link-hover focus-visible:outline-2">Read financial statements</Link>
        <Link href="/learn/VALUATION" className="rounded-sm text-link hover:text-link-hover focus-visible:outline-2">Understand valuation</Link>
      </section>
    </>
  );
}
