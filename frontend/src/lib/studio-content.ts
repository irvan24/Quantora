import { readFile, readdir } from "node:fs/promises";
import path from "node:path";
import { cache } from "react";
import type { LearnModule, LearnSubject, LessonSummary, StudioLesson, Term } from "./studio-types";

type Manifest = Pick<LearnModule, "id" | "title" | "level" | "status"> & Partial<Pick<LearnModule, "order" | "difficulty">> & {
  overview: string; lessons: { id: string; slug: string; metadata: string }[];
};
type Metadata = Omit<LessonSummary, "concepts" | "questionCount" | "description"> & {
  status: string; module: string; glossaryTerms: string[];
};

const publishedRoot = process.env.SAPIO_PLATFORM_CONTENT_ROOT;
const root = path.resolve(process.cwd(), publishedRoot || "../content-studio");
const preview = process.env.NODE_ENV === "development" && process.env.LEARN_DRAFT_PREVIEW === "true";
const read = (file: string) => readFile(file, "utf8");
async function json<T>(file: string): Promise<T> {
  return JSON.parse(await read(file)) as T;
}

function introduction(markdown: string) {
  return markdown.split(/\r?\n\s*\r?\n/).find((block) => !/^(?:#|\*\*)/.test(block.trim()))?.trim() ?? "";
}

export const loadStudio = cache(async () => {
  const modules: LearnModule[] = [];
  const subjects: LearnSubject[] = [];
  const lessons = new Map<string, StudioLesson>();
  const terms: Term[] = [];
  // Editorial drafts are read only by the explicitly enabled local dev server.
  if (!preview && !publishedRoot) return { subjects, modules, lessons, terms };
  const visible = (status: string) => status === "published" || (preview && ["draft", "review", "approved"].includes(status));
  const glossary = await json<{ terms: (Term & { reviewStatus: string })[] }>(path.join(root, "glossary/terms.json"));
  const availableTerms = glossary.terms.filter((term) => preview || ["approved", "published"].includes(term.reviewStatus));
  const byId = new Map(availableTerms.map((term) => [term.id, term]));
  const courses = path.join(root, "courses");
  for (const level of await readdir(courses, { withFileTypes: true })) {
    if (!level.isDirectory()) continue;
    const subject = await json<LearnSubject & { status: string }>(path.join(courses, level.name, "subject.json"));
    if (subject.id !== level.name) throw new Error("Invalid subject identifier");
    if (!visible(subject.status)) continue;
    const priorCount = modules.length;
    for (const directory of await readdir(path.join(courses, level.name), { withFileTypes: true })) {
      if (!directory.isDirectory()) continue;
      const base = path.join(courses, level.name, directory.name);
      const manifest = await json<Manifest>(path.join(base, "module.json"));
      if (manifest.id !== directory.name || manifest.level !== level.name) throw new Error("Invalid course manifest");
      if (!visible(manifest.status)) continue;
      const course: LearnModule = {
        id: manifest.id, level: manifest.level, title: manifest.title, status: manifest.status,
        description: introduction(await read(path.join(base, manifest.overview))), lessons: [],
        order: manifest.order ?? 1, difficulty: manifest.difficulty ?? "Beginner",
      };
      for (const entry of manifest.lessons) {
        const metadata = await json<Metadata>(path.join(base, entry.metadata));
        if (!visible(metadata.status)) continue;
        const lessonDir = path.join(base, entry.slug);
        const quiz = await json<{ lessonId: string; questions: StudioLesson["questions"] }>(path.join(lessonDir, "quiz.json"));
        if (metadata.id !== entry.id || metadata.slug !== entry.slug || metadata.module !== manifest.id ||
            quiz.lessonId !== entry.id || lessons.has(entry.id) || quiz.questions.some((question) =>
              !question.options.some((option) => option.id === question.correctOptionId) || !question.explanation)) {
          throw new Error(`Invalid lesson or quiz metadata for ${entry.id}`);
        }
        const lessonTerms = metadata.glossaryTerms.map((id) => {
          const term = byId.get(id);
          if (!term && preview) throw new Error(`Unknown glossary term ${id}`);
          return term ? [term] : [];
        }).flat();
        const source = await read(path.join(lessonDir, "lesson.md"));
        const visuals: StudioLesson["visuals"] = {};
        const markdown = source.replace(/^# .+\r?\n/, "").split(/^## Knowledge check\s*$/m)[0]
          .replace(/<!-- VISUAL_PLACEHOLDER\s+([\s\S]*?)-->/g, (_, fields: string) => {
            const id = /^id: ([\w-]+)$/m.exec(fields)?.[1];
            const purpose = /^purpose: (.+)$/m.exec(fields)?.[1];
            if (!id || !purpose) throw new Error(`Invalid visual in ${entry.id}`);
            visuals[id] = purpose;
            return `\n\n![${purpose}](./visual/${id})\n\n`;
          });
        const summary: LessonSummary = {
          id: metadata.id, title: metadata.title, slug: metadata.slug,
          level: metadata.level, estimatedMinutes: metadata.estimatedMinutes,
          description: introduction(source).replace(/\*+/g, ""),
          concepts: lessonTerms.map((term) => term.displayName), questionCount: quiz.questions.length,
        };
        course.lessons.push(summary);
        lessons.set(entry.id, {
          summary, markdown, terms: lessonTerms, visuals, questions: quiz.questions,
          sources: await json<StudioLesson["sources"]>(path.join(lessonDir, "sources.json")),
        });
      }
      if (course.lessons.length) modules.push(course);
    }
    if (modules.length > priorCount) subjects.push(subject);
  }
  subjects.sort((a, b) => a.order - b.order);
  const subjectOrder = new Map(subjects.map((subject) => [subject.id, subject.order]));
  modules.sort((a, b) => subjectOrder.get(a.level)! - subjectOrder.get(b.level)! || a.order - b.order);
  if (modules.length) terms.push(...availableTerms);
  return { subjects, modules, lessons, terms };
});
