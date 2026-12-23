"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { FormEvent, useEffect, useState } from "react";
import { AuthFrame } from "@/components/auth/auth-frame";
import { useAuth } from "@/components/auth/auth-provider";
import { postAuthPath, resendVerification } from "@/lib/auth";
import styles from "@/components/auth/auth.module.css";

export default function CheckEmailPage() {
  const router = useRouter();
  const { user, ready, logout, updateUser } = useAuth();
  const [email, setEmail] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!ready) return;
    if (user?.emailVerified) {
      router.replace(postAuthPath(user));
    }
  }, [ready, user, router]);

  async function onResend(event: FormEvent) {
    event.preventDefault();
    setSubmitting(true);
    setError(null);
    setMessage(null);
    try {
      await resendVerification(user ? undefined : email);
      setMessage("If an account needs verification, a new email is on its way.");
      if (user) {
        updateUser({ emailVerified: false });
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not send the email.");
    } finally {
      setSubmitting(false);
    }
  }

  async function onSignOut() {
    await logout();
    router.replace("/login");
  }

  return (
    <AuthFrame
      label="Check your email"
      footer={
        <p className={styles.switch}>
          Already verified? <Link href="/login">Sign in</Link>
        </p>
      }
    >
      <div className={styles.formWrap}>
        <h1>Check your email</h1>
        <p className={styles.supporting}>
          {user
            ? `We sent a verification link to ${user.email}. Open it to continue to Sapio.`
            : "Enter your email and we will send a verification link if the account still needs it."}
        </p>
        <form onSubmit={onResend} className={styles.fields} aria-busy={submitting}>
          {!user && (
            <label className={styles.field}>
              <span>Email</span>
              <input
                name="email"
                required
                type="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                autoComplete="email"
                className={styles.input}
              />
            </label>
          )}
          {error && (
            <p role="alert" className={styles.error}>
              {error}
            </p>
          )}
          {message && (
            <p role="status" className={styles.hint}>
              {message}
            </p>
          )}
          <button type="submit" disabled={submitting || !ready} className={styles.submit}>
            {submitting ? "Sending…" : "Resend verification email"}
          </button>
        </form>
        {user && (
          <button type="button" onClick={onSignOut} className={styles.secondary}>
            Sign out
          </button>
        )}
      </div>
    </AuthFrame>
  );
}
