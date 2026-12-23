import { CompanyWorkspace } from "@/components/company/company-workspace";

export default async function CompanyLayout({
  children,
  params,
}: {
  children: React.ReactNode;
  params: Promise<{ symbol: string }>;
}) {
  const { symbol } = await params;
  return <CompanyWorkspace symbol={decodeURIComponent(symbol)}>{children}</CompanyWorkspace>;
}
