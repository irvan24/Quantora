"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { AuthBrandPanel } from "@/components/auth/auth-brand-panel";
import { AuthForm, AuthSwitch } from "@/components/auth/auth-form";
import { useAuth } from "@/components/auth/auth-provider";
import { postAuthPath } from "@/lib/auth";
import localFont from "next/font/local";
import styles from "./auth.module.css";

const geist = localFont({
  src: "./fonts/geist-latin.woff2",
  weight: "100 900",
  display: "swap",
});

export function AuthScreen({ mode }: { mode: "login" | "signup" }) {
  const router = useRouter();
  const { user, ready } = useAuth();

  useEffect(() => {
    if (ready && user) {
      router.replace(postAuthPath(user));
    }
  }, [ready, user, router]);

  return (
    <div className={`${geist.className} ${styles.page}`}>
      <div className={styles.shell}>
        <AuthBrandPanel />
        <main
          className={styles.access}
          aria-label={
            mode === "signup" ? "Create a Sapio account" : "Sign in to Sapio"
          }
        >
          <Link href="/" className={styles.wordmark} aria-label="Sapio home">
            sapio
          </Link>
          <div className={styles.formArea}>
            {!ready || user ? (
              <p role="status" className={styles.status}>
                {user ? "Opening your workspace…" : "Loading…"}
              </p>
            ) : (
              <AuthForm key={mode} mode={mode} />
            )}
          </div>
          {ready && !user && <AuthSwitch mode={mode} />}
        </main>
      </div>
    </div>
  );
}
