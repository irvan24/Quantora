"use client";

import { api } from "./auth";
import { useApiQuery } from "./use-api-query";

export type LessonProgress = {
  lessonId: string; position: number; completed: boolean; updatedAt: string; completedAt?: string;
};

const endpoint = "/api/learn/progress";
export function useLearnProgress(enabled: boolean) {
  return useApiQuery(enabled ? "learn-progress" : null, (signal) => enabled
    ? api<LessonProgress[]>(endpoint, { signal, cache: "no-store" })
    : Promise.resolve([]));
}

export function saveLearnProgress(lessonId: string, position: number, completed: boolean) {
  return api<LessonProgress>(endpoint, {
    method: "PUT", body: JSON.stringify({ lessonId, position, completed }),
  });
}

export function submitLearnQuiz(lessonId: string, attemptId: string, score: number, questionCount: number) {
  return api<LessonProgress>(endpoint + "/quiz", {
    method: "POST", body: JSON.stringify({ lessonId, attemptId, score, questionCount }),
  });
}

type QuizAttempt = { attemptId: string; score: number; questionCount: number };
export function useLearnQuizAttempts(lessonId: string | null) {
  return useApiQuery(lessonId ? `learn-quiz-attempts:${lessonId}` : null, (signal) => lessonId
    ? api<QuizAttempt[]>(`${endpoint}/quiz/${encodeURIComponent(lessonId)}`, { signal, cache: "no-store" })
    : Promise.resolve([]));
}
