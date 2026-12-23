import { EconomyWorkspace } from "@/components/research/economy/economy-workspace";

export default async function CountryPage({ params, searchParams }: {
  params: Promise<{ countryCode: string }>;
  searchParams: Promise<{ indicator?: string; range?: string }>;
}) {
  const [{ countryCode }, { indicator, range }] = await Promise.all([params, searchParams]);
  const code = countryCode.toUpperCase();
  return <EconomyWorkspace key={code} code={code} indicatorId={typeof indicator === "string" ? indicator : undefined}
    years={range === "3" ? 3 : range === "5" ? 5 : 1} />;
}
