import { ResearchIndustries } from "@/components/research/research-industries";

export default async function IndustriesPage({ searchParams }: {
  searchParams: Promise<{ industry?: string | string[] }>;
}) {
  const { industry } = await searchParams;
  const selection = typeof industry === "string" ? industry : undefined;
  return <ResearchIndustries key={selection ?? "directory"} selection={selection} />;
}
