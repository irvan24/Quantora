import { notFound, redirect } from "next/navigation";
import { LessonView } from "@/components/learn/lesson-view";
import { getLesson } from "@/lib/learn";
import { loadStudio } from "@/lib/studio-content";
import { studioLessonPath } from "@/lib/studio-types";

export default async function LessonPage({ params }: { params: Promise<{ topic: string }> }) {
  const { topic } = await params;
  if (topic === "COMPOUND_INTEREST") {
    const { modules } = await loadStudio();
    for (const course of modules) {
      const lesson = course.lessons.find(({ slug }) => slug === "compound-interest");
      if (lesson) redirect(studioLessonPath(course, lesson));
    }
  }
  const lesson = getLesson(topic);
  if (!lesson) notFound();
  return <LessonView lesson={lesson} />;
}
