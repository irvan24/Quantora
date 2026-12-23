import Link from "next/link";
import { loadStudio } from "@/lib/studio-content";
import { studioLessonPath } from "@/lib/studio-types";

export default async function GlossaryPage({ searchParams }: { searchParams: Promise<{ q?: string }> }) {
  const q = (await searchParams).q?.trim() ?? "";
  const { terms, modules, lessons } = await loadStudio();
  const results = terms.filter((term) => `${term.displayName} ${term.definition}`.toLowerCase().includes(q.toLowerCase()));
  return <div className="mx-auto w-full max-w-3xl space-y-5 p-6 sm:p-10">
    <Link href="/learn" className="text-sm text-link">← Learn</Link>
    <h1 className="text-3xl font-bold">Glossary</h1>
    <form className="flex flex-wrap gap-3"><label htmlFor="term-query" className="sr-only">Search terms</label><input id="term-query" name="q" type="search" defaultValue={q} placeholder="Search terms" className="rounded-lg border border-edge bg-card p-2" /><button className="text-link">Search</button></form>
    {!results.length && <p>No terms found.</p>}
    <dl className="space-y-4">{results.map((term) => <div key={term.id} id={term.id} className="rounded-xl border border-edge bg-card p-4">
      <dt className="font-bold">{term.displayName}</dt><dd className="space-y-2 text-sm text-muted">
        <p>{term.definition}</p>
        {term.example && <p>{term.example}</p>}
        {!!term.relatedTerms?.length && <p>Related · {term.relatedTerms.map((id) => {
          const related = terms.find((item) => item.id === id);
          return related && <Link key={id} className="mr-3 text-link" href={q ? `/learn/glossary#${id}` : `#${id}`}>{related.displayName}</Link>;
        })}</p>}
        <ul>{modules.flatMap((module) => module.lessons.filter((lesson) => lessons.get(lesson.id)?.terms.some((entry) => entry.id === term.id)).map((lesson) => (
          <li key={lesson.id}><Link href={studioLessonPath(module, lesson)} className="text-link">{lesson.title}</Link></li>
        )))}</ul>
      </dd>
    </div>)}</dl>
  </div>;
}
