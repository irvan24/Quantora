"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useState } from "react";
import { AuthFrame } from "@/components/auth/auth-frame";
import { useAuth } from "@/components/auth/auth-provider";
import { inspectVerificationToken, postAuthPath, verifyEmail } from "@/lib/auth";
import styles from "@/components/auth/auth.module.css";

function VerifyEmailContent() {
  const router = useRouter();
  const params = useSearchParams();
  const token = params.get("token") ?? "";
  const { user, updateUser } = useAuth();
  const [status, setStatus] = useState<string>(token ? "loading" : "invalid");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!token) {
      return;
    }
    let cancelled = false;
    inspectVerificationToken(token)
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

  async function onConfirm() {
    setSubmitting(true);
    setError(null);
    try {
      const verified = await verifyEmail(token);
      if (user) {
        updateUser({ emailVerified: true, emailVerifiedAt: verified.emailVerifiedAt });
      }
      window.history.replaceState({}, "", "/verify-email");
      router.replace("/email-verified");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not verify this email.");
      setStatus("invalid");
    } finally {
      setSubmitting(false);
    }
  }

  const copy = copyFor(status);

  return (
    <AuthFrame
      label="Verify email"
      footer={
        <p className={styles.switch}>
          Need a new link? <Link href="/check-email">Resend verification email</Link>
        </p>
      }
    >
      <div className={styles.formWrap}>
        <h1>{copy.title}</h1>
        <p className={styles.supporting}>{copy.body}</p>
        {error && (
          <p role="alert" className={styles.error}>
            {error}
          </p>
        )}
        {status === "valid" && (
          <button type="button" onClick={onConfirm} disabled={submitting} className={styles.submit}>
            {submitting ? "Verifying…" : "Verify email address"}
          </button>
        )}
        {status === "already_verified" && (
          <Link href={user ? postAuthPath({ ...user, emailVerified: true }) : "/login"} className={`${styles.submit} ${styles.submitLink}`}>
            Continue
          </Link>
        )}
        {(status === "expired" || status === "invalid" || status === "already_used") && (
          <Link href="/check-email" className={`${styles.submit} ${styles.submitLink}`}>
            Request a new link
          </Link>
        )}
      </div>
    </AuthFrame>
  );
}

function copyFor(status: string) {
  switch (status) {
    case "loading":
      return { title: "Checking your link", body: "Please wait while we confirm this verification link." };
    case "valid":
      return { title: "Verify your email", body: "Confirm this email address to access your Sapio workspace." };
    case "expired":
      return { title: "This link has expired", body: "Request a new verification email to continue." };
    case "already_verified":
      return { title: "Email already verified", body: "This account is already confirmed. You can continue to Sapio." };
    case "already_used":
      return { title: "This link was already used", body: "Request a new verification email if you still need to confirm your account." };
    default:
      return { title: "This link is invalid", body: "The verification link is missing or no longer valid." };
  }
}

export function VerifyEmailScreen() {
  return (
    <Suspense fallback={<div className="min-h-screen bg-background" />}>
      <VerifyEmailContent />
    </Suspense>
  );
}
