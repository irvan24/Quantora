"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { LessonView } from "@/components/learn/lesson-view";
import { getLesson } from "@/lib/learn";

export default function LessonPage() {
  const params = useParams();
  const topic = typeof params.topic === "string" ? params.topic : "";
  const lesson = getLesson(topic);

  if (!lesson) {
    return (
      <div className="px-8 py-16">
        <h1 className="text-xl text-foreground">Lesson not found</h1>
        <Link href="/learn" className="mt-4 inline-block text-sm text-link hover:text-link-hover">
          Back to Learn
        </Link>
      </div>
    );
  }

  return <LessonView lesson={lesson} />;
}
