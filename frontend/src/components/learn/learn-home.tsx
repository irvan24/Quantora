"use client";

import Link from "next/link";
import { useState } from "react";
import type { Key } from "react-aria-components";
import { ArrowRight, BookOpen, ChartNoAxesCombined, Check, ChevronRight, Landmark, Search, Telescope } from "lucide-react";
import { Button, buttonClass } from "@/components/ui/button";
import { fieldClass } from "@/components/ui/field";
import { modulePath, studioLessonPath, type LearnModule, type LearnSubject, type OrderedLesson } from "@/lib/studio-types";
import { useLearnProgress, type LessonProgress } from "@/lib/use-learn-progress";
import { Accordion, AccordionItem, ProgressBar } from "./boardui-learn";
import styles from "./learn-home.module.css";

const chapterIcons = {
  foundations: BookOpen,
  "financial-analysis": ChartNoAxesCombined,
  valuation: Landmark,
  "investment-research": Telescope,
};

const actionSize = "inline-flex min-h-10 items-center justify-center gap-2 px-3 text-sm";

function lessonCount(count: number) {
  return `${count} ${count === 1 ? "lesson" : "lessons"}`;
}

function summarizeCourse(course: LearnModule, byLesson: Map<string, LessonProgress>) {
  const count = course.lessons.length;
  const completed = course.lessons.filter(({ id }) => byLesson.get(id)?.completed).length;
  const started = course.lessons.some(({ id }) => byLesson.has(id));
  return { course, count, completed, started };
}

export function LearnHome({ subjects, modules, hasGlossary, ordered, supplemental }: {
  subjects: LearnSubject[];
  modules: LearnModule[];
  hasGlossary: boolean;
  ordered: OrderedLesson[];
  supplemental: OrderedLesson[];
}) {
  const [searchOpen, setSearchOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [expanded, setExpanded] = useState<Set<Key>>();
  const progress = useLearnProgress(ordered.length > 0);
  const byLesson = new Map(progress.data?.map((record) => [record.lessonId, record]));
  const completed = ordered.filter(({ lesson }) => byLesson.get(lesson.id)?.completed).length;
  const started = ordered.some(({ lesson }) => byLesson.has(lesson.id));
  const pending = ordered.filter(({ lesson }) => !byLesson.get(lesson.id)?.completed);
  const next = pending.reduce<OrderedLesson | undefined>((latest, item) => {
    const saved = byLesson.get(item.lesson.id);
    if (!saved) return latest;
    return !latest || Date.parse(saved.updatedAt) > Date.parse(byLesson.get(latest.lesson.id)!.updatedAt) ? item : latest;
  }, undefined) ?? pending[0];
  const courses = modules.map((course) => summarizeCourse(course, byLesson));
  const completedCourses = courses.filter(({ count, completed }) => count > 0 && completed === count).length;
  const chapter = started ? next?.module.level : undefined;
  const normalizedQuery = query.trim().toLowerCase();
  const matches = normalizedQuery ? [...ordered, ...supplemental].filter(({ lesson }) =>
    lesson.title.toLowerCase().includes(normalizedQuery)
  ) : [];

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <h1 className="text-[34px] font-light tracking-[-0.02em] text-foreground">Learn</h1>
          <p className="mt-2 text-sm leading-6 text-muted">Build your financial knowledge, one lesson at a time.</p>
        </div>
        {ordered.length > 0 && (
          <div className="flex flex-wrap gap-1">
            <Button variant="secondary" className={actionSize} aria-expanded={searchOpen}
              aria-controls={searchOpen ? "learn-search" : undefined} onClick={() => setSearchOpen((open) => !open)}>
              <Search size={15} aria-hidden /> Search
            </Button>
            {hasGlossary && <Link href="/learn/glossary" className={buttonClass("secondary", actionSize)}>Glossary</Link>}
          </div>
        )}
      </header>

      {searchOpen && (
        <section id="learn-search" aria-label="Search lessons" className="grid gap-3 rounded-xl border border-edge bg-card p-4">
          <label htmlFor="learn-query" className="text-sm font-medium text-secondary">Search lessons</label>
          <input id="learn-query" className={fieldClass} type="search" value={query} onChange={(event) => setQuery(event.target.value)} />
          {normalizedQuery && (matches.length ? (
            <ul className="grid gap-1">
              {matches.map(({ module, lesson }) => (
                <li key={lesson.id}><Link className="block rounded-lg px-2 py-2 text-sm text-secondary hover:bg-hairline" href={studioLessonPath(module, lesson)}>
                  {lesson.title}
                </Link></li>
              ))}
            </ul>
          ) : <p role="status" className="text-sm text-muted">No matching lessons.</p>)}
        </section>
      )}

      {ordered.length > 0 ? (
        <>
          <section aria-labelledby="learn-progress" className="grid gap-5 rounded-xl border border-edge bg-card p-4 sm:p-6">
            <h2 id="learn-progress" className="text-lg font-semibold text-foreground">Your Progress</h2>
            {progress.error && <div role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted">
              <p>Couldn’t load your progress.</p>
              <Button variant="secondary" onClick={progress.reload} className={actionSize} disabled={progress.refreshing}>Retry</Button>
            </div>}
            {progress.loading && <p role="status" className="text-sm text-muted">Loading your progress…</p>}
            {progress.data && (
              <>
                <div className="grid gap-2">
                  <div className="flex items-center justify-between gap-3 text-sm">
                    <span className="text-secondary">Overall progress</span>
                    <span className="font-semibold tabular-nums text-foreground">{Math.floor(100 * completed / ordered.length)}%</span>
                  </div>
                  <ProgressBar value={completed} maxValue={ordered.length} aria-label="Overall progress"
                    valueLabel={`${completed} of ${ordered.length} lessons completed`} />
                </div>
                <dl className="grid grid-cols-2 gap-3">
                  <div className="grid gap-1">
                    <dt className="text-xs text-muted">Completed lessons</dt>
                    <dd className="text-lg font-semibold tabular-nums text-foreground">{completed}<span className="ml-1 text-sm font-normal text-muted">/ {ordered.length}</span></dd>
                  </div>
                  <div className="grid gap-1">
                    <dt className="text-xs text-muted">Completed courses</dt>
                    <dd className="text-lg font-semibold tabular-nums text-foreground">{completedCourses}<span className="ml-1 text-sm font-normal text-muted">/ {courses.length}</span></dd>
                  </div>
                </dl>
                {next ? (
                  <div className="flex flex-wrap items-center justify-between gap-3 border-t border-edge pt-4">
                    <div className="min-w-0">
                      <p className="text-xs text-muted">{byLesson.has(next.lesson.id) ? "Resume lesson" : "Next lesson"}</p>
                      <p className="mt-1 text-sm font-semibold text-foreground">{next.lesson.title}</p>
                    </div>
                    <Link href={studioLessonPath(next.module, next.lesson)} className={buttonClass("accent", actionSize)}>
                      {started ? "Continue Learning" : "Start Learning"} <ArrowRight size={15} aria-hidden />
                    </Link>
                  </div>
                ) : <p className="border-t border-edge pt-4 text-sm text-secondary">You’ve completed all lessons in this learning path.</p>}
              </>
            )}
          </section>

          <section aria-labelledby="learn-chapters" className="grid gap-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 id="learn-chapters" className="text-lg font-semibold text-foreground">Chapters</h2>
              <Link href="/learn/catalog" className="inline-flex min-h-9 items-center gap-1.5 rounded-md px-2 text-sm text-muted hover:bg-hairline hover:text-foreground">
                Browse catalog <ChevronRight size={14} aria-hidden />
              </Link>
            </div>
            <Accordion allowsMultipleExpanded expandedKeys={expanded ?? new Set(chapter ? [chapter] : [])} onExpandedChange={setExpanded}>
              {subjects.map((subject, index) => {
                const chapterCourses = courses.filter(({ course }) => course.level === subject.id);
                const count = chapterCourses.reduce((sum, course) => sum + course.count, 0);
                const done = chapterCourses.reduce((sum, course) => sum + course.completed, 0);
                const number = String(index + 1).padStart(2, "0");
                const Icon = chapterIcons[subject.id as keyof typeof chapterIcons] ?? BookOpen;
                return (
                  <AccordionItem key={subject.id} id={subject.id} icon={Icon}
                    title={<><span className="mr-2 font-normal tabular-nums text-muted" aria-hidden>{number}</span>{subject.title}</>}
                    description={subject.description}
                    summary={<span className="flex shrink-0 flex-wrap items-center gap-x-3 gap-y-1 text-xs tabular-nums text-muted sm:flex-col sm:items-end">
                      <span>{lessonCount(count)}</span>
                      {progress.data && (done === count
                        ? <span className="inline-flex items-center gap-1 text-secondary"><Check size={13} aria-hidden /> Complete</span>
                        : <span>{done}/{count} completed</span>)}
                    </span>}>
                    <ul className="divide-y divide-edge border-t border-edge px-3 sm:px-4">
                      {chapterCourses.map(({ course, count, completed, started }) => (
                        <li key={course.id}>
                          <Link href={modulePath(course)} className="flex min-w-0 items-center gap-3 rounded-lg px-2 py-2.5 text-secondary hover:bg-hairline hover:text-foreground sm:gap-4">
                            <div className="min-w-0 flex-1">
                              <p className="text-sm font-semibold">{course.title}</p>
                              <p className="mt-1 text-xs text-muted">{lessonCount(count)}</p>
                            </div>
                            {progress.data && <span className="shrink-0 text-xs tabular-nums text-muted">
                              {completed === count ? "Complete" : started ? (completed ? `${completed}/${count} completed` : "In progress") : "Not started"}
                            </span>}
                            <ChevronRight className="size-4 shrink-0 text-muted" aria-hidden />
                          </Link>
                        </li>
                      ))}
                    </ul>
                  </AccordionItem>
                );
              })}
            </Accordion>
          </section>
        </>
      ) : <p className="rounded-xl border border-edge bg-card p-4 text-sm text-muted">No chapters are available yet.</p>}
    </div>
  );
}
