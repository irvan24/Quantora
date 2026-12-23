"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { FormEvent, Suspense, useEffect, useState } from "react";
import { AuthFrame } from "@/components/auth/auth-frame";
import { inspectResetToken, resetPassword } from "@/lib/auth";
import styles from "@/components/auth/auth.module.css";

function ResetPasswordContent() {
  const params = useSearchParams();
  const token = params.get("token") ?? "";
  const [status, setStatus] = useState(token ? "loading" : "invalid");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [done, setDone] = useState(false);

  useEffect(() => {
    if (!token) {
      return;
    }
    let cancelled = false;
    inspectResetToken(token)
      .then((result) => {
        if (!cancelled) setStatus(result.status);
      })
      .catch(() => {
        if (!cancelled) setStatus("invalid");
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (password !== confirmPassword) {
      setError("The new passwords don’t match.");
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      await resetPassword(token, password);
      window.history.replaceState({}, "", "/reset-password");
      setDone(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Reset failed.");
    } finally {
      setSubmitting(false);
    }
  }

  if (done) {
    return (
      <AuthFrame label="Password reset successful">
        <div className={styles.formWrap}>
          <h1>Password reset successful</h1>
          <p className={styles.supporting}>Your password has been changed. Sign in with your new password.</p>
          <Link href="/login" className={`${styles.submit} ${styles.submitLink}`}>
            Back to login
          </Link>
        </div>
      </AuthFrame>
    );
  }

  const blocked = status !== "valid" && status !== "loading";

  return (
    <AuthFrame
      label="Reset password"
      footer={
        <p className={styles.switch}>
          <Link href="/login">Back to login</Link>
        </p>
      }
    >
      <div className={styles.formWrap}>
        <h1>{blocked ? "This link is no longer valid" : "Choose a new password"}</h1>
        <p className={styles.supporting}>
          {status === "expired"
            ? "This reset link has expired. Request a new one from the sign-in page."
            : blocked
              ? "The reset link is missing, invalid, or already used."
              : "Use at least 8 characters, including a letter and a number."}
        </p>
        {status === "valid" && (
          <form onSubmit={onSubmit} className={styles.fields} aria-busy={submitting}>
            <label className={styles.field}>
              <span>New password</span>
              <input
                type="password"
                required
                minLength={8}
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                autoComplete="new-password"
                className={styles.input}
              />
            </label>
            <label className={styles.field}>
              <span>Confirm new password</span>
              <input
                type="password"
                required
                minLength={8}
                value={confirmPassword}
                onChange={(event) => setConfirmPassword(event.target.value)}
                autoComplete="new-password"
                className={styles.input}
              />
            </label>
            <p className={styles.hint}>At least 8 characters, including a letter and a number.</p>
            {error && (
              <p role="alert" className={styles.error}>
                {error}
              </p>
            )}
            <button type="submit" disabled={submitting} className={styles.submit}>
              {submitting ? "Saving…" : "Update password"}
            </button>
          </form>
        )}
        {blocked && (
          <Link href="/forgot-password" className={`${styles.submit} ${styles.submitLink}`}>
            Request a new link
          </Link>
        )}
      </div>
    </AuthFrame>
  );
}

export function ResetPasswordScreen() {
  return (
    <Suspense fallback={<div className="min-h-screen bg-background" />}>
      <ResetPasswordContent />
    </Suspense>
  );
}
