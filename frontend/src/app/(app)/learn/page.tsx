import { LearnHome } from "@/components/learn/learn-home";
import { loadStudio } from "@/lib/studio-content";

export default async function LearnPage() {
  const { subjects, modules, terms } = await loadStudio();
  return <LearnHome subjects={subjects} modules={modules} glossary={terms} />;
}
