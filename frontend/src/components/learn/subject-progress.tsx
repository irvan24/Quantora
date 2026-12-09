"use client";

import { useLearnProgress } from "@/lib/use-learn-progress";

export function SubjectProgress({ lessonIds }: { lessonIds: string[] }) {
  const { data } = useLearnProgress(lessonIds.length > 0);
  if (!data) return null;
  const completed = data.filter((entry) => entry.completed && lessonIds.includes(entry.lessonId)).length;
  return <p className="text-sm text-muted">{completed} of {lessonIds.length} lessons completed</p>;
}
