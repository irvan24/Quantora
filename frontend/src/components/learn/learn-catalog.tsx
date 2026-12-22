"use client";

import Link from "next/link";
import { useState } from "react";
import { Check, ChevronRight } from "lucide-react";
import { getOnboarding } from "@/lib/onboarding";
import { homeModel } from "@/lib/home";
import { useApiQuery } from "@/lib/use-api-query";
import {
  asLessonTopic,
  FOUNDATION_TOPICS,
  lessonPath,
  listLessons,
  type Lesson,
  type LessonTopic,
  readCompletedLessons,
} from "@/lib/learn";

export function LearnCatalog() {
  // Lesson progress is a per-device convenience, so it stays in this browser.
  const [completed] = useState<Set<LessonTopic>>(() => readCompletedLessons());
  const plan = useApiQuery("learn-recommendations", async (signal) => {
    const lessons = homeModel(await getOnboarding(signal)).lessons;
    return lessons.map((l) => asLessonTopic(l.topic)).filter((t): t is LessonTopic => t != null);
  });
  const recommended = plan.data && plan.data.length > 0 ? plan.data : FOUNDATION_TOPICS;
  const loading = plan.loading;

  const recommendedLessons = listLessons(recommended);
  const foundationLessons = listLessons(FOUNDATION_TOPICS);

  return (
    <div className="mx-auto flex w-full max-w-[900px] flex-col gap-10 px-4 py-10 sm:px-8 sm:py-14">
      <header>
        <h1 className="text-[34px] font-light tracking-[-0.02em] text-foreground">Learn</h1>
        <p className="mt-3 max-w-[52ch] text-[15px] leading-relaxed text-muted">
          Short lessons tied to your plan. Complete them at your pace — progress is saved on this device.
        </p>
      </header>

      <section>
        <h2 className="text-[10.5px] font-semibold tracking-[0.16em] text-dim uppercase">
          {loading ? "Recommended" : "From your plan"}
        </h2>
        <div className="mt-4 flex flex-col gap-2">
          {recommendedLessons.map((lesson) => (
            <LessonCard key={lesson.topic} lesson={lesson} done={completed.has(lesson.topic)} />
          ))}
        </div>
      </section>

      <section id="foundations">
        <h2 className="text-[10.5px] font-semibold tracking-[0.16em] text-dim uppercase">Foundations</h2>
        <div className="mt-4 flex flex-col gap-2">
          {foundationLessons.map((lesson) => (
            <LessonCard key={lesson.topic} lesson={lesson} done={completed.has(lesson.topic)} />
          ))}
        </div>
      </section>
    </div>
  );
}

function LessonCard({ lesson, done }: { lesson: Lesson; done: boolean }) {
  return (
    <Link
      href={lessonPath(lesson.topic)}
      className="flex items-center gap-4 rounded-xl border border-edge bg-card px-4 py-4 hover:border-line-strong hover:bg-surface-raised"
    >
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-[15px] font-medium text-foreground">{lesson.title}</span>
          {done ? (
            <span className="inline-flex items-center gap-1 text-[11px] font-medium text-positive">
              <Check size={12} strokeWidth={2} aria-hidden="true" />
              Done
            </span>
          ) : null}
        </div>
        <p className="mt-1 text-[13px] text-muted">{lesson.subtitle}</p>
        <p className="mt-1 text-[12px] text-dim">{lesson.durationMinutes} min</p>
      </div>
      <ChevronRight size={18} className="shrink-0 text-dim" strokeWidth={1.7} aria-hidden="true" />
    </Link>
  );
}
