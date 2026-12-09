"use client";

import Link from "next/link";
import { useState } from "react";
import { ArrowRight, BookOpen, ChevronRight, Search } from "lucide-react";
import { studioLessonPath, type LearnModule, type LearnSubject, type Term } from "@/lib/studio-types";
import { useLearnProgress } from "@/lib/use-learn-progress";
import styles from "./learn-home.module.css";

function Geometry({ kind }: { kind: string }) {
  return (
    <div className={styles.art} data-kind={kind} aria-hidden="true">
      <span /><span /><span /><span />
    </div>
  );
}

export function LearnHome({ subjects, modules, glossary }: { subjects: LearnSubject[]; modules: LearnModule[]; glossary: Term[] }) {
  const [panel, setPanel] = useState<"search" | "glossary" | null>(null);
  const [query, setQuery] = useState("");
  const progress = useLearnProgress(modules.length > 0);
  const previewLessons = modules.flatMap((module) => module.lessons.map((lesson) => ({ module, lesson })));
  const matches = previewLessons.filter(({ lesson }) => lesson.title.toLowerCase().includes(query.trim().toLowerCase()));
  const saved = progress.data ?? [];
  const completed = previewLessons.filter(({ lesson }) => saved.some((item) => item.lessonId === lesson.id && item.completed)).length;
  const active = modules.filter((module) => module.lessons.some((lesson) => saved.some((item) => item.lessonId === lesson.id))).length;
  const unfinished = previewLessons.filter(({ lesson }) => !saved.some((item) => item.lessonId === lesson.id && item.completed));
  const next = saved.map((item) => unfinished.find(({ lesson }) => lesson.id === item.lessonId)).find(Boolean) ?? unfinished[0];
  return (
    <div className={styles.page}>
      <div className={styles.inner}>
        <header className={styles.header}>
          <h1>Learn</h1>
          <div className={styles.actions}>
            <button type="button" aria-expanded={panel === "search"} aria-controls={panel === "search" ? "learn-search" : undefined}
              onClick={() => setPanel(panel === "search" ? null : "search")}>
              <Search size={16} aria-hidden="true" /> Search
            </button>
            <button type="button" aria-expanded={panel === "glossary"} aria-controls={panel === "glossary" ? "learn-glossary" : undefined}
              onClick={() => setPanel(panel === "glossary" ? null : "glossary")}>
              <BookOpen size={16} aria-hidden="true" /> Glossary
            </button>
          </div>
        </header>

        {panel === "search" && (
          <section className={styles.panel} id="learn-search" aria-label="Search lessons">
            <label htmlFor="learn-query">Search lessons</label>
            <input id="learn-query" type="search" value={query} onChange={(event) => setQuery(event.target.value)} />
            {matches.length ? (
              <ul>
                {matches.map(({ module, lesson }) => (
                  <li key={lesson.id}><Link href={studioLessonPath(module, lesson)}>{lesson.title}</Link></li>
                ))}
              </ul>
            ) : <p>No matching lessons.</p>}
          </section>
        )}
        {panel === "glossary" && (
          <section className={styles.panel} id="learn-glossary" aria-label="Glossary preview">
            <h2><Link href="/learn/glossary">Open glossary <ArrowRight size={14} aria-hidden="true" /></Link></h2>
            {!glossary.length && <p>No glossary entries available.</p>}
            <dl>{glossary.slice(0, 5).map(({ displayName: term, definition }) => (
              <div key={term}><dt>{term}</dt><dd>{definition}</dd></div>
            ))}</dl>
          </section>
        )}

        {progress.error && <p role="alert">Progress unavailable. <button onClick={progress.reload}>Retry</button></p>}
        {progress.loading && <p role="status">Loading your progress…</p>}
        {progress.data && (
          <section aria-labelledby="learn-progress">
            <h2 id="learn-progress">Your progress</h2>
            <dl className={styles.stats}>
              <div><dt>Completed lessons</dt><dd>{completed} <span>/ {previewLessons.length}</span></dd></div>
              <div><dt>Active modules</dt><dd>{active}</dd></div>
            </dl>
          </section>
        )}
        {progress.data && next && (
          <section aria-labelledby="learn-continue">
            <h2 id="learn-continue">{active ? "Continue learning" : "Start learning"}</h2>
            <div className={styles.continueCard}>
              <div className={styles.continueText}>
                <p>{next.module.title}</p>
                <h3>{next.lesson.title}</h3>
                <Link className={styles.primary} href={studioLessonPath(next.module, next.lesson)}>
                  {saved.some((item) => item.lessonId === next.lesson.id) ? "Continue" : "Start lesson"} <ArrowRight size={16} aria-hidden="true" />
                </Link>
              </div>
              <Geometry kind="continue" />
            </div>
          </section>
        )}

        <section aria-labelledby="learn-subjects">
          <div className={styles.sectionHeader}>
            <h2 id="learn-subjects">Subjects</h2>
            <Link href="/learn/catalog">View all <ArrowRight size={15} aria-hidden="true" /></Link>
          </div>
          {!modules.length && <p>No modules available yet.</p>}
          <ul className={styles.subjects}>
            {subjects.map((subject) => {
              const count = modules.filter((module) => module.level === subject.id).length;
              return <li key={subject.id}>
                <Link className={styles.subject} href={`/learn/catalog/${subject.id}`}>
                  <Geometry kind="foundation" />
                  <div className={styles.subjectText}>
                    <div><h3>{subject.title}</h3><p>{count} {count === 1 ? "module" : "modules"}</p></div>
                    <ChevronRight size={17} aria-hidden="true" />
                  </div>
                </Link>
              </li>;
            })}
          </ul>
        </section>
      </div>
    </div>
  );
}
