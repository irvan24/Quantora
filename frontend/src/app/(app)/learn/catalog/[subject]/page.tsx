import Link from "next/link";
import { notFound } from "next/navigation";
import { loadStudio } from "@/lib/studio-content";
import { SubjectProgress } from "@/components/learn/subject-progress";
import { modulePath, studioLessonPath } from "@/lib/studio-types";

export default async function SubjectPage({ params }: { params: Promise<{ subject: string }> }) {
  const { subject: id } = await params;
  const { subjects, modules, ordered, supplemental, preview } = await loadStudio();
  const subject = subjects.find((entry) => entry.id === id);
  if (!subject) notFound();
  const courses = modules.filter((module) => module.level === id);
  return <div className="mx-auto w-full max-w-5xl space-y-6 p-6 sm:p-10">
    <Link href="/learn/catalog" className="text-sm text-link">← Explore subjects</Link>
    <h1 className="text-3xl font-bold">{subject.title}</h1>
    <p className="text-muted">{subject.description}</p>
    <SubjectProgress lessonIds={courses.flatMap((course) => course.lessons.map((lesson) => lesson.id))} />
    {preview && <section aria-labelledby="beta-order">
      <h2 id="beta-order" className="font-bold">Learning sequence</h2>
      <ol className="list-decimal space-y-2 pl-6">
        {ordered.filter(({ module }) => module.level === id).map(({ lesson, module }) => (
          <li key={lesson.id}><Link className="text-link" href={studioLessonPath(module, lesson)}>{lesson.title}</Link></li>
        ))}
      </ol>
    </section>}
    <ul className="grid gap-4 sm:grid-cols-2">{courses.map((module) => (
      <li key={module.id}><Link href={modulePath(module)} className="block h-full space-y-2 rounded-xl border border-edge bg-card p-5 hover:border-link">
        <h2 className="font-bold">{module.title}</h2><p className="text-sm text-muted">{module.description}</p>
        <p className="text-sm text-link">{module.difficulty} · {module.lessons.length} lessons</p>
      </Link></li>
    ))}</ul>
    {supplemental.some(({ module }) => module.level === id) && <details>
      <summary>Supplemental lessons</summary>
      <ul className="space-y-2 pl-6">
        {supplemental.filter(({ module }) => module.level === id).map(({ lesson, module }) => (
          <li key={lesson.id}><Link className="text-link" href={studioLessonPath(module, lesson)}>{lesson.title}</Link></li>
        ))}
      </ul>
    </details>}
  </div>;
}
