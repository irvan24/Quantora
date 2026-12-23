import { EconomyDirectory } from "@/components/research/economy/economy-directory";

export default function EconomyLayout({ children }: { children: React.ReactNode }) {
  return <EconomyDirectory>{children}</EconomyDirectory>;
}
