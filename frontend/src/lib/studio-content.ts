import { readFile, readdir } from "node:fs/promises";
import path from "node:path";
import { cache } from "react";
import type { OrderedLesson, LearnModule, LearnSubject, LessonSummary, StudioLesson, Term } from "./studio-types";

type Manifest = Pick<LearnModule, "id" | "title" | "level" | "status"> & Partial<Pick<LearnModule, "order" | "difficulty">> & {
  overview: string; lessons: { id: string; slug: string; metadata: string }[];
};
type Metadata = Omit<LessonSummary, "concepts" | "questionCount" | "description"> & {
  status: string; module: string; glossaryTerms: string[];
};

type BetaEntry = { id: string; slug: string; moduleManifestPath: string; metadataPath: string };
type BetaUnit = BetaEntry & { discipline: string; sequence: number; revision: number; existingPrerequisites: string[]; recommendedBridgeReview: string[] };
type BetaManifest = { units: BetaUnit[]; supplementalRoutes: BetaEntry[] };

const publishedRoot = process.env.SAPIO_PLATFORM_CONTENT_ROOT;
const root = path.resolve(process.cwd(), publishedRoot || "../content-studio");
const preview = process.env.NODE_ENV === "development" && process.env.LEARN_DRAFT_PREVIEW === "true";
const betaPath = "curriculum/beta-curriculum-manifest.json";
const read = (file: string) => readFile(file, "utf8");
async function json<T>(file: string): Promise<T> {
  return JSON.parse(await read(file)) as T;
}

function introduction(markdown: string) {
  return markdown.split(/\r?\n\s*\r?\n/).find((block) => !/^(?:#|\*\*)/.test(block.trim()))?.trim() ?? "";
}

function learnerMarkdown(markdown: string) {
  return markdown
    .replace(/^## What you['\u2019]ll learn[ \t]*\r?\n(?:^(?!##[ \t]).*(?:\r?\n|$))*/gim, "")
    .replace(/\s*\[C\d+\]/g, "")
    .replace(/\n{3,}/g, "\n\n");
}

export const loadStudio = cache(async () => {
  const modules: LearnModule[] = [];
  const subjects: LearnSubject[] = [];
  const lessons = new Map<string, StudioLesson>();
  const terms: Term[] = [];
  const routes = new Map<string, OrderedLesson>();
  const ordered: OrderedLesson[] = [];
  const supplemental: OrderedLesson[] = [];
  const prerequisites = new Map<string, { required: string[]; refreshers: string[] }>();
  const result = () => ({ subjects, modules, lessons, terms, routes, ordered, supplemental, prerequisites, preview });
  // Editorial drafts are read only by the explicitly enabled local dev server.
  if (!preview && !publishedRoot) return result();
  const visible = (status: string) => status === "published" || (preview && ["draft", "review", "approved"].includes(status));
  const glossary = await json<{ terms: (Term & { reviewStatus: string })[] }>(path.join(root, "glossary/terms.json"));
  const availableTerms = glossary.terms.filter((term) => preview || ["approved", "published"].includes(term.reviewStatus));
  const byId = new Map(availableTerms.map((term) => [term.id, term]));
  const beta = preview ? await json<BetaManifest>(path.join(root, betaPath)) : null;
  const betaEntries = new Map([...(beta?.units ?? []), ...(beta?.supplementalRoutes ?? [])].map((entry) => [entry.id, entry]));
  const betaUnits = new Map(beta?.units.map((unit) => [unit.id, unit]));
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
        const approved = betaEntries.get(entry.id);
        if (beta && !approved) continue;
        if (approved && (approved.slug !== entry.slug
          || approved.moduleManifestPath !== `content-studio/courses/${level.name}/${directory.name}/module.json`
          || approved.metadataPath !== `content-studio/courses/${level.name}/${directory.name}/${entry.metadata}`)) {
          throw new Error(`Beta route mismatch for ${entry.id}`);
        }
        const metadata = await json<Metadata & { version: number }>(path.join(base, entry.metadata));
        const unit = betaUnits.get(entry.id);
        if (unit && unit.revision !== metadata.version) throw new Error(`Beta revision mismatch for ${entry.id}`);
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
        const markdown = learnerMarkdown(source.replace(/^# .+\r?\n/, "").split(/^## Knowledge check\s*$/m)[0]
          .replace(/<!-- VISUAL_PLACEHOLDER\s+([\s\S]*?)-->/g, (_, fields: string) => {
            const id = /^id: ([\w-]+)$/m.exec(fields)?.[1];
            const purpose = /^purpose: (.+)$/m.exec(fields)?.[1];
            const type = /^type: (.+)$/m.exec(fields)?.[1];
            const description = /^description: (.+)$/m.exec(fields)?.[1];
            if (!id || !purpose || !type || !description) throw new Error(`Invalid visual in ${entry.id}`);
            visuals[id] = { id, purpose, type, description };
            return `\n\n![${purpose}](./visual/${id})\n\n`;
          }));
        const summary: LessonSummary = {
          id: metadata.id, title: metadata.title, slug: metadata.slug,
          level: metadata.level, estimatedMinutes: metadata.estimatedMinutes,
          description: introduction(source).replace(/\*+/g, ""),
          concepts: lessonTerms.map((term) => term.displayName), questionCount: quiz.questions.length,
        };
        if (!beta || unit) course.lessons.push(summary);
        routes.set(entry.id, { module: course, lesson: summary });
        lessons.set(entry.id, {
          summary, markdown, terms: lessonTerms, visuals, questions: quiz.questions,
          sources: await json<StudioLesson["sources"]>(path.join(lessonDir, "sources.json")),
        });
      }
      if (course.lessons.length) {
        course.lessons.sort((a, b) => beta ? betaUnits.get(a.id)!.sequence - betaUnits.get(b.id)!.sequence : 0);
        modules.push(course);
      }
    }
    if (modules.length > priorCount) {
      const firstUnit = beta?.units.find((unit) => routes.get(unit.id)?.module.level === subject.id);
      subjects.push(firstUnit ? { ...subject, title: firstUnit.discipline } : subject);
    }
  }
  subjects.sort((a, b) => a.order - b.order);
  const subjectOrder = new Map(subjects.map((subject) => [subject.id, subject.order]));
  modules.sort((a, b) => subjectOrder.get(a.level)! - subjectOrder.get(b.level)! || a.order - b.order);
  if (beta) {
    for (const [index, unit] of beta.units.entries()) {
      const match = routes.get(unit.id);
      if (!match || unit.sequence !== index + 1 || prerequisites.has(unit.id)
          || [...unit.existingPrerequisites, ...unit.recommendedBridgeReview].some((id) => !prerequisites.has(id))) {
        throw new Error(`Invalid beta sequence at ${unit.id}`);
      }
      ordered.push(match);
      prerequisites.set(unit.id, { required: unit.existingPrerequisites, refreshers: unit.recommendedBridgeReview });
    }
    for (const unit of beta.supplementalRoutes) {
      const match = routes.get(unit.id);
      if (!match || betaUnits.has(unit.id)) throw new Error(`Invalid supplemental route ${unit.id}`);
      supplemental.push(match);
    }
    modules.sort((a, b) => betaUnits.get(a.lessons[0].id)!.sequence - betaUnits.get(b.lessons[0].id)!.sequence);
    subjects.sort((a, b) => ordered.findIndex(({ module }) => module.level === a.id)
      - ordered.findIndex(({ module }) => module.level === b.id));
  } else {
    ordered.push(...modules.flatMap((module) => module.lessons.map((lesson) => ({ module, lesson }))));
  }
  if (modules.length) terms.push(...availableTerms);
  return result();
});

const caseFiles = {
  "nova-technologies": "Nova Technologies financial dossier",
  "nova-technologies-valuation": "Nova Technologies valuation dossier",
  "nova-technologies-research": "Nova Technologies research dossier",
  "fundamental-research-walkthrough": "Fundamental research walkthrough",
};

export async function loadStudioCase(id: string) {
  if (!preview || !Object.hasOwn(caseFiles, id)) return null;
  const title = caseFiles[id as keyof typeof caseFiles];
  const markdown = await read(path.join(root, "curriculum", `${id}.md`));
  return { title, markdown: markdown.replace(/^# .+\r?\n/, "")
    .replace(/\]\(([a-z-]+)\.md\)/g, (original, target: string) =>
      Object.hasOwn(caseFiles, target) ? `](/learn/case/${target})` : original) };
}
