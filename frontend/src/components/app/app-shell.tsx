"use client";

import { Menu } from "lucide-react";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { AppHeader } from "@/components/app/app-header";
import { AppSidebar } from "@/components/app/app-sidebar";
import { AskQuantora } from "@/components/app/ask-quantora";
import { useAuth } from "@/components/auth/auth-provider";

/** Pages that use the full width and only show the mobile menu button instead of the header. */
const HEADERLESS_SECTIONS = ["/journal", "/plan", "/learn"];

export function AppShell({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const hideHeader = HEADERLESS_SECTIONS.some((section) => pathname === section || pathname.startsWith(`${section}/`));
  const { user, ready } = useAuth();
  const [askOpen, setAskOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);

  useEffect(() => {
    if (!ready) {
      return;
    }
    if (!user) {
      router.replace("/login");
      return;
    }
    if (!user.onboardingCompleted) {
      router.replace("/onboarding");
    }
  }, [ready, user, router]);

  if (!ready || !user || !user.onboardingCompleted) {
    return <div className="min-h-screen bg-background" />;
  }

  return (
    <div className="flex min-h-screen bg-background text-foreground">
      <div className="hidden lg:block">
        <AppSidebar onAsk={() => setAskOpen((open) => !open)} />
      </div>

      {menuOpen && (
        <div className="fixed inset-0 z-30 lg:hidden">
          <button
            type="button"
            className="absolute inset-0 bg-black/50"
            aria-label="Close menu"
            onClick={() => setMenuOpen(false)}
          />
          <div className="relative z-40 h-full w-[242px]">
            <AppSidebar
              onAsk={() => {
                setAskOpen(true);
                setMenuOpen(false);
              }}
              onClose={() => setMenuOpen(false)}
            />
          </div>
        </div>
      )}

      <main className="flex min-w-0 flex-1 flex-col">
        {hideHeader ? (
          <div className="flex items-center border-b border-line px-4 py-3 lg:hidden">
            <button
              type="button"
              className="flex h-9 w-9 items-center justify-center rounded-lg text-dim hover:text-foreground"
              onClick={() => setMenuOpen(true)}
              aria-label="Open menu"
            >
              <Menu size={18} strokeWidth={1.8} aria-hidden="true" />
            </button>
          </div>
        ) : (
          <AppHeader user={user} onMenu={() => setMenuOpen(true)} />
        )}
        {children}
      </main>

      <AskQuantora open={askOpen} onClose={() => setAskOpen(false)} />
    </div>
  );
}
