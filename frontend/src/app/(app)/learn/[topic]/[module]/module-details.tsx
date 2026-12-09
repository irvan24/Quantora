"use client";

import Link from "next/link";
import type { CSSProperties } from "react";
import {
  ArrowRight, BookOpen, Clock3,
  GraduationCap, ListChecks,
} from "lucide-react";
import { studioLessonPath, type LearnModule } from "@/lib/studio-types";
import { useLearnProgress } from "@/lib/use-learn-progress";
import styles from "./module-details.module.css";

export function ModuleDetails({ module }: { module: LearnModule }) {
  const { lessons } = module;
  const progress = useLearnProgress(true);
  return (
    <div className={styles.page}>
      <div className={styles.inner}>
        <nav className={styles.breadcrumb} aria-label="Breadcrumb">
          <ol>
            <li><Link href="/learn">Learn</Link></li>
            <li className="capitalize">{module.level}</li>
            <li aria-current="page">{module.title}</li>
          </ol>
        </nav>

        <section className={styles.overview} aria-labelledby="module-title">
          <div className={styles.overviewBody}>
            <h1 id="module-title">{module.title}</h1>
            <p>{module.description}</p>
          </div>
          <ul className={styles.facts} aria-label="Module details">
            <li><BookOpen aria-hidden="true" /> {lessons.length} lessons</li>
            <li><Clock3 aria-hidden="true" /> {lessons.reduce((sum, lesson) => sum + lesson.estimatedMinutes, 0)} min reading</li>
            <li><GraduationCap aria-hidden="true" /> <span className="capitalize">{module.difficulty}</span></li>
            <li><ListChecks aria-hidden="true" /> {lessons.filter((lesson) => lesson.questionCount).length} quizzes</li>
          </ul>
        </section>

        <section aria-labelledby="module-lessons">
          <h2 id="module-lessons">Lessons</h2>
          <p className={styles.notice}>Editorial preview · {module.status}</p>
          {progress.error && <p role="alert">Progress unavailable. <button onClick={progress.reload}>Retry</button></p>}
          {!lessons.length && <p>No lessons available.</p>}
          <ol className={styles.lessons}>
            {lessons.map((lesson, index) => {
              const { id, title, description, concepts, questionCount, estimatedMinutes } = lesson;
              const saved = progress.data?.find((item) => item.lessonId === id);
              const value = saved?.completed ? 100 : Math.min(saved?.position ?? 0, 99);
              const status = saved?.completed ? "Completed" : saved ? "In progress" : "Not started";
              const action = !progress.data ? "Open lesson" : saved?.completed ? "Review lesson" : saved ? "Continue lesson" : "Start lesson";
              return (
                <li key={id}>
                  <Link className={styles.lesson} href={studioLessonPath(module, lesson)} aria-labelledby={`${id}-title ${id}-action`}>
                    <div className={styles.lessonTop}>
                      <div className={styles.lessonIdentity}>
                        <span className={styles.icon}><BookOpen size={22} strokeWidth={1.6} aria-hidden="true" /></span>
                        <span>Lesson {String(index + 1).padStart(2, "0")}</span>
                      </div>
                      {progress.data && <span className={styles.ring} style={{ "--progress": `${value}%` } as CSSProperties}
                        role="progressbar" aria-label={`${title} progress`} aria-valuenow={value} aria-valuetext={`${value}% — ${status}`}>
                        <span aria-hidden="true">{value}%</span>
                      </span>}
                    </div>
                    <h3 id={`${id}-title`}>{title}</h3>
                    <p className={styles.description}>{description}</p>
                    <p className={styles.lessonMeta}>{estimatedMinutes} min reading <span aria-hidden="true">·</span> {questionCount} quiz questions</p>
                    <ul className={styles.tags} aria-label="Key concepts">{concepts.map((concept) => <li key={concept}>{concept}</li>)}</ul>
                    <span id={`${id}-action`} className={styles.action}>{action} <ArrowRight size={16} aria-hidden="true" /></span>
                  </Link>
                </li>
              );
            })}
          </ol>
        </section>
      </div>
    </div>
  );
}
