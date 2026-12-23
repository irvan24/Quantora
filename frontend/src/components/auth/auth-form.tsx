"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { FormEvent, useRef, useState } from "react";
import { useAuth } from "@/components/auth/auth-provider";
import { postAuthPath } from "@/lib/auth";
import { Eye, EyeOff } from "lucide-react";
import styles from "./auth.module.css";

type AuthFormProps = {
  mode: "login" | "signup";
};

export function AuthForm({ mode }: AuthFormProps) {
  const router = useRouter();
  const { login, register } = useAuth();
  const isSignup = mode === "signup";
  const [firstName, setFirstName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [termsAccepted, setTermsAccepted] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const submissionInFlight = useRef(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submissionInFlight.current) return;
    setError(null);

    if (isSignup && !termsAccepted) {
      setError("Confirm you understand Sapio is not investment advice.");
      return;
    }

    submissionInFlight.current = true;
    setSubmitting(true);
    try {
      const user = isSignup
        ? await register({ firstName, email, password, termsAccepted })
        : await login(email, password);
      router.replace(postAuthPath(user));
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Something went wrong. Try again.",
      );
    } finally {
      submissionInFlight.current = false;
      setSubmitting(false);
    }
  }

  return (
    <div className={styles.formWrap}>
      <h1>{isSignup ? "Create your account" : "Welcome back"}</h1>
      <p className={styles.supporting}>
        {isSignup
          ? "Start researching with more clarity."
          : "Sign in to continue your research."}
      </p>
      <form
        onSubmit={onSubmit}
        aria-busy={submitting}
        aria-describedby={error ? "auth-error" : undefined}
      >
        <fieldset disabled={submitting} className={styles.fields}>
          {isSignup && (
            <label className={styles.field}>
              <span>First name</span>
              <input
                name="firstName"
                required
                value={firstName}
                onChange={(event) => setFirstName(event.target.value)}
                autoComplete="given-name"
                placeholder="Your first name"
                className={styles.input}
              />
            </label>
          )}
          <label className={styles.field}>
            <span>Email</span>
            <input
              name="email"
              required
              type="email"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              autoComplete="email"
              autoCapitalize="none"
              spellCheck={false}
              placeholder="you@example.com"
              className={styles.input}
            />
          </label>
          <div className={styles.field}>
            <div className={styles.passwordLabel}>
              <label htmlFor="password">Password</label>
              {!isSignup && (
                <Link href="/forgot-password">Forgot password?</Link>
              )}
            </div>
            <div className={styles.passwordInput}>
              <input
                id="password"
                name="password"
                required
                minLength={isSignup ? 8 : undefined}
                pattern={isSignup ? "(?=.*[A-Za-z])(?=.*\\d).+" : undefined}
                title={
                  isSignup
                    ? "At least 8 characters, including a letter and a number"
                    : undefined
                }
                type={showPassword ? "text" : "password"}
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                placeholder="Enter your password"
                autoComplete={isSignup ? "new-password" : "current-password"}
                aria-describedby={isSignup ? "password-hint" : undefined}
                className={styles.input}
              />
              <button
                type="button"
                className={styles.visibility}
                onClick={() => setShowPassword((value) => !value)}
                aria-label={showPassword ? "Hide password" : "Show password"}
                aria-pressed={showPassword}
              >
                {showPassword ? (
                  <EyeOff size={17} strokeWidth={1.5} aria-hidden="true" />
                ) : (
                  <Eye size={17} strokeWidth={1.5} aria-hidden="true" />
                )}
              </button>
            </div>
            {isSignup && (
              <span id="password-hint" className={styles.hint}>
                At least 8 characters, including a letter and a number.
              </span>
            )}
          </div>
          {isSignup && (
            <label className={styles.consent}>
              <input
                name="termsAccepted"
                type="checkbox"
                checked={termsAccepted}
                onChange={(event) => setTermsAccepted(event.target.checked)}
              />
              <span>
                I understand Sapio is an education and research tool, not
                investment advice.
              </span>
            </label>
          )}
          {error && (
            <p id="auth-error" role="alert" className={styles.error}>
              {error}
            </p>
          )}
          <button type="submit" disabled={submitting} className={styles.submit}>
            {submitting
              ? "Please wait…"
              : isSignup
                ? "Create account"
                : "Sign in"}
          </button>
        </fieldset>
      </form>
    </div>
  );
}

export function AuthSwitch({ mode }: AuthFormProps) {
  const isSignup = mode === "signup";
  return (
    <p className={styles.switch}>
      {isSignup ? "Already have an account?" : "Don’t have an account?"}{" "}
      <Link href={isSignup ? "/login" : "/signup"}>
        {isSignup ? "Sign in" : "Sign up"}
      </Link>
    </p>
  );
}
