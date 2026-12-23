export function industryPath(slug: string) {
  return `/research/industries?industry=${encodeURIComponent(slug)}`;
}

export type IndustrySummary = {
  id: string;
  slug: string;
  name: string;
  status: "DRAFT" | "PUBLISHED";
};
