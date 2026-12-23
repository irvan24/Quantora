"use client";

import Link from "next/link";
import { FormEvent, useState } from "react";
import { AuthFrame } from "@/components/auth/auth-frame";
import { requestPasswordReset } from "@/lib/auth";
import styles from "@/components/auth/auth.module.css";

export default function ForgotPasswordPage() {
  const [email, setEmail] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await requestPasswordReset(email);
      setMessage("If an account exists for this email, a reset link is on its way.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Request failed.");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthFrame
      label="Forgot password"
      footer={
        <p className={styles.switch}>
          Remembered your password? <Link href="/login">Sign in</Link>
        </p>
      }
    >
      <div className={styles.formWrap}>
        <h1>Forgot password?</h1>
        <p className={styles.supporting}>Enter your email. We never confirm whether an account exists.</p>
        <form onSubmit={onSubmit} className={styles.fields} aria-busy={submitting}>
          <label className={styles.field}>
            <span>Email</span>
            <input
              type="email"
              required
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              autoComplete="email"
              className={styles.input}
            />
          </label>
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
          <button type="submit" disabled={submitting} className={styles.submit}>
            {submitting ? "Sending…" : "Send reset link"}
          </button>
        </form>
      </div>
    </AuthFrame>
  );
}
