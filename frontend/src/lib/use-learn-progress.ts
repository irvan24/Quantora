"use client";

import { useAuth } from "@/components/auth/auth-provider";
import { api } from "./auth";
import { useApiQuery } from "./use-api-query";

export type LessonProgress = {
  lessonId: string; position: number; completed: boolean; updatedAt: string; completedAt?: string;
};

const endpoint = "/api/learn/progress";
export function useLearnProgress(enabled: boolean) {
  const { user } = useAuth();
  return useApiQuery(enabled && user ? `learn-progress:${user.id}` : null, (signal) => enabled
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
  const { user } = useAuth();
  return useApiQuery(lessonId && user ? `learn-quiz-attempts:${user.id}:${lessonId}` : null, (signal) => lessonId
    ? api<QuizAttempt[]>(`${endpoint}/quiz/${encodeURIComponent(lessonId)}`, { signal, cache: "no-store" })
    : Promise.resolve([]));
}
