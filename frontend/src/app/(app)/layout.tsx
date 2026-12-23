import { AppShell } from "@/components/app/app-shell";

/**
 * Every signed-in page shares one shell, so the sidebar, header and the auth/onboarding gate
 * stay mounted while navigating instead of remounting with each page.
 */
export default function AppLayout({ children }: { children: React.ReactNode }) {
  return <AppShell>{children}</AppShell>;
}
