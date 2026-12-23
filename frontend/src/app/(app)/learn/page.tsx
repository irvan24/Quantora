import { LearnHome } from "@/components/learn/learn-home";
import { loadStudio } from "@/lib/studio-content";

export default async function LearnPage() {
  const { subjects, modules, terms, ordered, supplemental } = await loadStudio();
  return <LearnHome subjects={subjects} modules={modules} hasGlossary={terms.length > 0} ordered={ordered} supplemental={supplemental} />;
}
