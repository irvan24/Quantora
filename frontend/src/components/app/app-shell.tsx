"use client";

import { Menu } from "lucide-react";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { AppHeader } from "@/components/app/app-header";
import { AppSidebar } from "@/components/app/app-sidebar";
import { AskQuantora } from "@/components/app/ask-quantora";
import { SAPIO_AI_PATH } from "@/components/sapio-ai/navigation";
import { useAuth } from "@/components/auth/auth-provider";

/** Pages that use the full width and only show the mobile menu button instead of the header. */
const HEADERLESS_SECTIONS = ["/journal", "/plan", "/learn"];

export function AppShell({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const compact = pathname === SAPIO_AI_PATH || pathname.startsWith(`${SAPIO_AI_PATH}/`);
  const immersiveLesson = pathname.startsWith("/learn/") && pathname.split("/").filter(Boolean).length === 4;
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
    <div className={`flex bg-background text-foreground ${compact ? "h-dvh overflow-hidden" : "min-h-screen"}`}>
      {!immersiveLesson && <div className={`sticky top-0 hidden h-dvh shrink-0 ${compact ? "md:block" : "lg:block"}`}>
        <AppSidebar compact={compact} onAsk={() => setAskOpen((open) => !open)} />
      </div>}

      {!immersiveLesson && menuOpen && (
        <div className={`fixed inset-0 z-30 ${compact ? "md:hidden" : "lg:hidden"}`}>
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
        {immersiveLesson ? null : compact ? (
          <div className="flex items-center gap-3 border-b border-line px-3 py-2 md:hidden">
            <button
              type="button"
              className="grid size-10 place-items-center rounded-lg text-muted hover:text-foreground"
              onClick={() => setMenuOpen(true)}
              aria-label="Open menu"
            >
              <Menu size={18} aria-hidden="true" />
            </button>
            <span className="text-sm font-semibold">Sapio AI</span>
          </div>
        ) : hideHeader ? (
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
