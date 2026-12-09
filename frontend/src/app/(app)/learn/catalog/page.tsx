import Link from "next/link";
import { loadStudio } from "@/lib/studio-content";

export default async function CatalogPage() {
  const { subjects, modules } = await loadStudio();
  return <div className="mx-auto w-full max-w-5xl space-y-6 p-6 sm:p-10">
    <Link href="/learn" className="text-sm text-link">← Learn</Link>
    <h1 className="text-3xl font-bold">Explore subjects</h1>
    {!subjects.length && <p>No subjects available yet.</p>}
    <ul className="grid gap-4 sm:grid-cols-2">{subjects.map((subject) => {
      const courses = modules.filter((module) => module.level === subject.id);
      return <li key={subject.id}><Link href={`/learn/catalog/${subject.id}`} className="block h-full space-y-2 rounded-xl border border-edge bg-card p-5 hover:border-link">
        <h2 className="font-bold">{subject.title}</h2><p className="text-sm text-muted">{subject.description}</p>
        <p className="text-sm text-muted">{courses.length} modules · {courses.reduce((sum, course) => sum + course.lessons.length, 0)} lessons</p>
        <p className="text-sm text-link">{[...new Set(courses.map((course) => course.difficulty))].join(" · ")}</p>
      </Link></li>;
    })}</ul>
  </div>;
}
