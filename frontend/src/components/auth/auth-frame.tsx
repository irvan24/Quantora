"use client";

import Link from "next/link";
import localFont from "next/font/local";
import { AuthBrandPanel } from "@/components/auth/auth-brand-panel";
import styles from "./auth.module.css";

const geist = localFont({
  src: "./fonts/geist-latin.woff2",
  weight: "100 900",
  display: "swap",
});

export function AuthFrame({
  label,
  children,
  footer,
}: {
  label: string;
  children: React.ReactNode;
  footer?: React.ReactNode;
}) {
  return (
    <div className={`${geist.className} ${styles.page}`}>
      <div className={styles.shell}>
        <AuthBrandPanel />
        <main className={styles.access} aria-label={label}>
          <Link href="/" className={styles.wordmark} aria-label="Sapio home">
            sapio
          </Link>
          <div className={styles.formArea}>{children}</div>
          {footer}
        </main>
      </div>
    </div>
  );
}
