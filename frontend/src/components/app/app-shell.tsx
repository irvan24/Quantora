"use client";

import { usePathname, useRouter } from "next/navigation";
import { useEffect, useLayoutEffect, useRef } from "react";
import { AppHeader } from "@/components/app/app-header";
import { AppSidebar } from "@/components/app/app-sidebar";
import { useAuth } from "@/components/auth/auth-provider";
import { SAPIO_AI_PATH } from "@/components/sapio-ai/navigation";

export function AppShell({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const chat = pathname === SAPIO_AI_PATH || pathname.startsWith(`${SAPIO_AI_PATH}/`);
  const { user, ready } = useAuth();
  const drawer = useRef<HTMLDialogElement>(null);
  const content = useRef<HTMLElement>(null);

  useEffect(() => {
    if (!ready) return;
    if (!user) router.replace("/login");
    else if (user.emailVerified === false) router.replace("/check-email");
    else if (!user.onboardingCompleted) router.replace("/onboarding");
  }, [ready, user, router]);

  useLayoutEffect(() => {
    if (!window.location.hash && content.current) content.current.scrollTop = 0;
    drawer.current?.close();
  }, [pathname]);

  useEffect(() => {
    const desktop = window.matchMedia("(min-width: 48rem)");
    function closeOnDesktop(event: MediaQueryListEvent) {
      if (event.matches) drawer.current?.close();
    }
    desktop.addEventListener("change", closeOnDesktop);
    return () => desktop.removeEventListener("change", closeOnDesktop);
  }, []);

  if (!ready || !user || user.emailVerified === false || !user.onboardingCompleted) {
    return <div className="sapio-app h-dvh bg-app-shell" />;
  }

  return (
    <div className="sapio-app app-workspace-shell relative flex h-dvh gap-2.5 overflow-clip bg-app-shell p-2.5 text-foreground">
      <a href="#sapio-content" className="sr-only z-50 focus:not-sr-only focus:absolute focus:rounded-lg focus:bg-card focus:p-3">
        Skip to content
      </a>
      <div className="relative z-30 hidden shrink-0 md:block">
        <AppSidebar user={user} />
      </div>
      <div className="flex min-h-0 min-w-0 flex-1 flex-col gap-1">
        <AppHeader onMenu={() => drawer.current?.showModal()} />
        <main
          id="sapio-content"
          ref={content}
          tabIndex={-1}
          className={`flex min-h-0 min-w-0 flex-1 flex-col rounded-[22px] bg-workspace outline-none ${chat ? "overflow-hidden" : "overflow-x-hidden overflow-y-auto overscroll-y-contain"}`}
        >
          {children}
        </main>
      </div>
      <dialog
        id="sapio-navigation"
        ref={drawer}
        aria-label="Navigation"
        className="fixed inset-y-0 left-0 m-0 h-dvh max-h-none w-[min(85vw,240px)] max-w-none bg-app-shell p-2.5 text-foreground backdrop:bg-black/50"
        onClick={(event) => {
          if (event.target === event.currentTarget) drawer.current?.close();
        }}
      >
        <AppSidebar
          user={user}
          onClose={() => drawer.current?.close()}
        />
      </dialog>
    </div>
  );
}
