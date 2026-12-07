import { SapioWorkspace } from "@/components/sapio-ai/sapio-workspace";

export default function SapioLayout({ children }: { children: React.ReactNode }) {
  return <><SapioWorkspace />{children}</>;
}
