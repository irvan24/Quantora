import { notFound } from "next/navigation";
import { loadStudio } from "@/lib/studio-content";
import { ModuleDetails } from "./module-details";

export default async function ModulePage({ params }: { params: Promise<{ topic: string; module: string }> }) {
  const { topic, module: id } = await params;
  const studio = await loadStudio();
  const course = studio.modules.find((entry) => entry.level === topic && entry.id === id);
  if (!course) notFound();
  return <ModuleDetails module={course} />;
}
