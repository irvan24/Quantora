import { notFound } from "next/navigation";
import { StudioReader } from "@/components/learn/studio-reader";
import { studioLessonPath } from "@/lib/studio-types";
import { loadStudio } from "@/lib/studio-content";

export default async function LessonPage({ params }: {
  params: Promise<{ topic: string; module: string; lesson: string }>;
}) {
  const { topic, module: id, lesson: slug } = await params;
  const studio = await loadStudio();
  const route = [...studio.routes.values()].find(({ module, lesson }) =>
    module.level === topic && module.id === id && lesson.slug === slug);
  if (!route) notFound();
  const lesson = studio.lessons.get(route.lesson.id);
  if (!lesson) notFound();
  const index = studio.ordered.findIndex(({ lesson: item }) => item.id === lesson.summary.id);
  const pathAt = (position: number) => {
    const adjacent = studio.ordered[position];
    return adjacent && studioLessonPath(adjacent.module, adjacent.lesson);
  };
  return <StudioReader key={lesson.summary.id} module={route.module} lesson={lesson}
    preview={studio.preview} supplemental={index < 0}
    previousPath={index >= 0 ? pathAt(index - 1) : undefined}
    nextPath={index >= 0 ? pathAt(index + 1) : undefined} />;
}
