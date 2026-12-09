import { notFound } from "next/navigation";
import { StudioReader } from "@/components/learn/studio-reader";
import { studioLessonPath } from "@/lib/studio-types";
import { loadStudio } from "@/lib/studio-content";

export default async function LessonPage({ params }: {
  params: Promise<{ topic: string; module: string; lesson: string }>;
}) {
  const { topic, module: id, lesson: slug } = await params;
  const studio = await loadStudio();
  const course = studio.modules.find((entry) => entry.level === topic && entry.id === id);
  const summary = course?.lessons.find((entry) => entry.slug === slug);
  const lesson = summary && studio.lessons.get(summary.id);
  if (!course || !lesson) notFound();
  const ordered = studio.modules.flatMap((module) => module.lessons.map((item) => ({
    id: item.id, path: studioLessonPath(module, item),
  })));
  const index = ordered.findIndex((entry) => entry.id === lesson.summary.id);
  return <StudioReader key={lesson.summary.id} module={course} lesson={lesson}
    previousPath={ordered[index - 1]?.path} nextPath={ordered[index + 1]?.path} />;
}
