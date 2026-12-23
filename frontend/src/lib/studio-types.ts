export type Term = { id: string; displayName: string; definition: string; example?: string; relatedTerms?: string[] };
export type LessonSummary = {
  id: string; slug: string; title: string; description: string;
  estimatedMinutes: number; level: string; concepts: string[]; questionCount: number;
};
export type LearnSubject = { id: string; title: string; description: string; order: number };
export type LearnModule = {
  id: string; level: string; title: string; description: string; status: string;
  lessons: LessonSummary[];
  difficulty: "Beginner" | "Intermediate" | "Advanced";
  order: number;
};
export type Question = {
  id: string; prompt: string; options: { id: string; text: string }[];
  correctOptionId: string; explanation: string;
};
export type OrderedLesson = { module: LearnModule; lesson: LessonSummary };
export type VisualSpec = { id: string; type: string; purpose: string; description: string };
export type StudioLesson = {
  summary: LessonSummary; markdown: string; terms: Term[]; questions: Question[];
  sources: { id: string; title: string; publisher: string; url: string }[];
  visuals: Record<string, VisualSpec>;
};

export function modulePath(module: LearnModule) {
  return `/learn/${module.level}/${module.id}`;
}

export function studioLessonPath(module: LearnModule, lesson: LessonSummary) {
  return `${modulePath(module)}/${lesson.slug}`;
}
