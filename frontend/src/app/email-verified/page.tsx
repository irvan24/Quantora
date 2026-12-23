"use client";

import Link from "next/link";
import { AuthFrame } from "@/components/auth/auth-frame";
import { useAuth } from "@/components/auth/auth-provider";
import { postAuthPath } from "@/lib/auth";
import styles from "@/components/auth/auth.module.css";

export default function EmailVerifiedPage() {
  const { user } = useAuth();
  const href = user ? postAuthPath({ ...user, emailVerified: true }) : "/login";

  return (
    <AuthFrame label="Email verified">
      <div className={styles.formWrap}>
        <h1>Email verified</h1>
        <p className={styles.supporting}>Your email address is confirmed. You can continue to Sapio.</p>
        <Link href={href} className={`${styles.submit} ${styles.submitLink}`}>
          Continue
        </Link>
      </div>
    </AuthFrame>
  );
}
