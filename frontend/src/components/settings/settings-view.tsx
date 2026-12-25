"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { type FormEvent, type ReactNode, useRef, useState, useSyncExternalStore } from "react";
import { ArrowRight, ChartNoAxesCombined, Gauge, Monitor, Shield, UserRound, Database } from "lucide-react";
import { useAuth } from "@/components/auth/auth-provider";
import { Button, buttonClass } from "@/components/ui/button";
import { platformContextFor, stagePlatformQuestion } from "@/lib/sapio-platform";
import { SAPIO_AI_PATH } from "@/components/sapio-ai/navigation";
import { fieldClass } from "@/components/ui/field";
import { clearSession, displayName, initials, resendVerification, type AuthUser } from "@/lib/auth";
import { formatLongDate } from "@/lib/format";
import { getThemePreference, setTheme, subscribeToTheme, type ThemePreference } from "@/lib/theme";
import { changePassword, deleteAccount, updateProfile } from "@/lib/user";
import { useApiQuery } from "@/lib/use-api-query";
import { getUsage, type UsageMeter } from "@/lib/usage";
import { isPublicDemo } from "@/lib/demo";

const sections = [
  { id: "profile", label: "Profile", Icon: UserRound },
  { id: "appearance", label: "Appearance", Icon: Monitor },
  { id: "investment-profile", label: "Investment profile", Icon: ChartNoAxesCombined },
  { id: "security", label: "Security", Icon: Shield },
  { id: "usage", label: "Usage", Icon: Gauge },
  { id: "privacy", label: "Privacy & data", Icon: Database },
].filter((section) => !(isPublicDemo() && section.id === "investment-profile"));

const actionClass = "inline-flex min-h-10 items-center justify-center gap-2 px-4 text-sm";
const cardClass = "rounded-xl border border-edge bg-card p-4 sm:p-6";
const fieldLabelClass = "grid min-w-0 gap-1.5 text-sm font-medium text-secondary";
const themeOptions: { value: ThemePreference; label: string }[] = [
  { value: "light", label: "Light" },
  { value: "dark", label: "Dark" },
  { value: "system", label: "System" },
];

export function SettingsView({ user }: { user: AuthUser }) {
  const { updateUser } = useAuth();

  return (
    <div className="mx-auto w-full max-w-[1080px] px-4 py-8 sm:px-8 sm:py-12">
      <header className="mb-7 border-b border-edge pb-6 sm:mb-9">
        <h1 className="text-[34px] font-light tracking-[-0.02em] text-foreground">Settings</h1>
        <p className="mt-2 text-sm leading-6 text-muted">Manage your Sapio account and preferences.</p>
      </header>

      <div className="grid items-start gap-8 md:grid-cols-[180px_minmax(0,1fr)] lg:gap-12">
        <nav aria-label="Settings sections" className="md:sticky md:top-6">
          <ul className="grid grid-cols-2 gap-1 sm:grid-cols-3 md:grid-cols-1">
            {sections.map(({ id, label, Icon }) => (
              <li key={id}>
                <a
                  href={`#${id}`}
                  className="flex min-h-11 items-center gap-2.5 rounded-lg px-2.5 py-2 text-sm font-medium text-secondary hover:bg-hairline hover:text-foreground"
                >
                  <Icon aria-hidden="true" size={16} className="shrink-0 text-muted" />
                  {label}
                </a>
              </li>
            ))}
          </ul>
        </nav>

        <div className="grid min-w-0 gap-9">
          <Section id="profile" title="Profile" description="Your name, email address, and account details.">
            <AccountSection user={user} onSaved={updateUser} />
          </Section>

          <Section id="appearance" title="Appearance" description="Choose how Sapio looks on this browser.">
            <Appearance />
          </Section>

          {!isPublicDemo() && (
            <Section id="investment-profile" title="Investment profile" description="Review the answers that shape your investment plan.">
              <div className={cardClass}>
                <SettingsLink href="/plan/edit" label="Edit investor profile">
                  Update your goals, time horizon, and investing experience.
                </SettingsLink>
              </div>
            </Section>
          )}

          <Section id="security" title="Security" description="Manage your password and current session.">
            <SecuritySection />
            <SessionSection />
          </Section>

          <Section id="usage" title="Usage" description="See the limits for this account and when they reset.">
            <UsageSection />
          </Section>

          <Section id="privacy" title="Privacy & data" description="Manage your conversations and account data.">
            <div className={cardClass}>
              <SettingsLink href={SAPIO_AI_PATH} label="Open Sapio AI"
                onNavigate={() => stagePlatformQuestion(user.id, "", platformContextFor("/settings"))}>
                {isPublicDemo()
                  ? "Review or delete individual conversations from the sidebar."
                  : "Open History in Sapio AI to review or delete individual conversations."}
              </SettingsLink>
            </div>
            <DangerZone />
          </Section>
        </div>
      </div>
    </div>
  );
}

function Section({ id, title, description, children }: {
  id: string;
  title: string;
  description: string;
  children: ReactNode;
}) {
  return (
    <section aria-labelledby={id} className="grid gap-3">
      <header>
        <h2 id={id} tabIndex={-1} className="scroll-mt-6 text-lg font-semibold text-foreground">{title}</h2>
        <p className="mt-1 text-sm leading-6 text-muted">{description}</p>
      </header>
      {children}
    </section>
  );
}

function SettingsLink({ href, label, children, onNavigate }: {
  href: string; label: string; children: ReactNode; onNavigate?: () => void;
}) {
  return (
    <div className="flex flex-col items-start gap-4 sm:flex-row sm:items-center sm:justify-between">
      <p className="text-sm leading-6 text-muted">{children}</p>
      <Link href={href} onNavigate={onNavigate} className={buttonClass("secondary", `${actionClass} shrink-0`)}>
        {label} <ArrowRight size={14} aria-hidden="true" />
      </Link>
    </div>
  );
}

function Appearance() {
  const preference = useSyncExternalStore(subscribeToTheme, getThemePreference, () => "dark");

  return (
    <fieldset className={cardClass}>
      <legend className="sr-only">Color theme</legend>
      <p className="mb-3 text-sm font-semibold text-foreground" aria-hidden="true">Color theme</p>
      <div className="grid grid-cols-3 gap-1 rounded-xl border border-edge bg-input p-1 sm:max-w-xs">
        {themeOptions.map(({ value, label }) => (
          <label key={value} className="cursor-pointer">
            <input
              type="radio"
              name="sapio-theme"
              value={value}
              className="peer sr-only"
              checked={preference === value}
              onChange={() => setTheme(value)}
            />
            <span className="grid min-h-10 place-items-center rounded-lg px-1 text-sm font-semibold text-muted hover:text-foreground peer-checked:bg-surface-selected peer-checked:text-foreground peer-focus-visible:outline-2 peer-focus-visible:outline-outline-accent">
              {label}
            </span>
          </label>
        ))}
      </div>
    </fieldset>
  );
}

function SessionSection() {
  const router = useRouter();
  const { logout } = useAuth();
  const [busy, setBusy] = useState(false);

  async function signOut() {
    setBusy(true);
    try {
      await logout();
      router.replace("/login");
    } catch {
      // The auth client clears the local session even if server sign-out fails.
      window.location.replace("/login");
    }
  }

  return (
    <div className={`${cardClass} flex flex-wrap items-center justify-between gap-4`}>
      <div>
        <h3 className="text-sm font-semibold text-foreground">Current session</h3>
        <p className="mt-1 text-sm leading-6 text-muted">Sign out of Sapio on this device.</p>
      </div>
      <Button variant="secondary" className={actionClass} onClick={signOut} disabled={busy}>
        {busy ? "Signing out…" : "Sign out"}
      </Button>
    </div>
  );
}

function AccountSection({
  user,
  onSaved,
}: {
  user: AuthUser;
  onSaved: (patch: Partial<AuthUser>) => void;
}) {
  const [saved, setSaved] = useState(false);
  const [firstName, setFirstName] = useState(user.firstName);
  const [lastName, setLastName] = useState(user.lastName ?? "");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [resendMessage, setResendMessage] = useState<string | null>(null);
  const [resending, setResending] = useState(false);

  const memberSince = formatLongDate(user.createdAt);
  const name = [displayName(user), user.lastName].filter(Boolean).join(" ");
  const verified = user.emailVerified !== false;

  async function onResendVerification() {
    setResending(true);
    setResendMessage(null);
    try {
      await resendVerification();
      setResendMessage("Verification email sent.");
    } catch (err) {
      setResendMessage(err instanceof Error ? err.message : "Could not send the verification email.");
    } finally {
      setResending(false);
    }
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    setError(null);
    try {
      const profile = await updateProfile(firstName.trim(), lastName.trim());
      onSaved(profile);
      setFirstName(profile.firstName);
      setLastName(profile.lastName ?? "");
      setSaved(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save your profile.");
    } finally {
      setSaving(false);
    }
  }

  const changed = firstName.trim() !== user.firstName || lastName.trim() !== (user.lastName ?? "");

  return (
    <div className={cardClass}>
      <div className="flex min-w-0 items-center gap-3.5">
        <div aria-hidden="true" className="grid size-11 shrink-0 place-items-center rounded-full bg-surface-selected text-sm font-semibold text-secondary">
          {initials(user)}
        </div>
        <div className="min-w-0">
          <h3 className="break-words text-sm font-semibold text-foreground">{name}</h3>
          <p className="break-all text-sm text-muted">{user.email}</p>
          <p className="mt-1 text-xs text-muted">{verified ? "Verified" : "Unverified"}</p>
          {memberSince && <p className="mt-1 text-xs text-muted">Member since {memberSince}</p>}
          {!verified && (
            <div className="mt-3">
              <Button type="button" variant="secondary" className={actionClass} onClick={onResendVerification} disabled={resending}>
                {resending ? "Sending…" : "Resend verification email"}
              </Button>
              {resendMessage && <p role="status" className="mt-2 text-sm text-muted">{resendMessage}</p>}
            </div>
          )}
        </div>
      </div>
      <form onSubmit={onSubmit} className="mt-5 grid gap-4 border-t border-edge pt-5">
        <div className="grid gap-4 sm:grid-cols-2">
          <label className={fieldLabelClass}>
            First name
            <input className={fieldClass} value={firstName} autoComplete="given-name" maxLength={100}
              disabled={saving} required onChange={(event) => {
                setFirstName(event.target.value);
                setSaved(false);
              }} />
          </label>
          <label className={fieldLabelClass}>
            Last name
            <input className={fieldClass} value={lastName} autoComplete="family-name" maxLength={100}
              disabled={saving} required onChange={(event) => {
                setLastName(event.target.value);
                setSaved(false);
              }} />
          </label>
        </div>
        {error && <p role="alert" className="text-sm text-danger-text">{error}</p>}
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" className={actionClass}
            disabled={saving || !changed || !firstName.trim() || !lastName.trim()}>
            {saving ? "Saving…" : "Save changes"}
          </Button>
          <span role="status" className="text-sm text-positive">{saved ? "Profile saved." : ""}</span>
        </div>
      </form>
    </div>
  );
}

function UsageSection() {
  const query = useApiQuery("settings-usage", getUsage, "Could not load usage.");

  if (query.loading) {
    return <div className={cardClass}><p className="text-sm text-muted">Loading usage…</p></div>;
  }
  if (query.error || !query.data) {
    return (
      <div className={cardClass}>
        <p role="alert" className="text-sm text-danger-text">{query.error ?? "Could not load usage."}</p>
        <Button type="button" variant="secondary" className={`${actionClass} mt-3`} onClick={query.reload}>
          Try again
        </Button>
      </div>
    );
  }

  const usage = query.data;
  const rows: { label: string; period: string; meter: UsageMeter }[] = [
    { label: "Sapio AI messages", period: "Today", meter: usage.chatMessages },
    { label: "Web searches", period: "This month", meter: usage.webSearches },
    { label: "Document analyses", period: "This month", meter: usage.documentAnalyses },
    { label: "Deep Research", period: "This month", meter: usage.deepResearch },
    { label: "Simultaneous generations", period: "Now", meter: usage.concurrentGenerations },
  ];

  return (
    <div className={cardClass}>
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h3 className="text-sm font-semibold text-foreground">{usage.plan === "PRO" ? "Pro" : "Free"} plan</h3>
        <p className="text-xs text-muted">Limits are enforced on the server.</p>
      </div>
      <ul className="mt-4 grid gap-4">
        {rows.map(({ label, period, meter }) => (
          <UsageRow key={label} label={label} period={period} meter={meter} />
        ))}
      </ul>
    </div>
  );
}

function UsageRow({ label, period, meter }: { label: string; period: string; meter: UsageMeter }) {
  const unlimited = meter.limit <= 0;
  const ratio = meter.limit > 0 ? Math.min(1, meter.used / meter.limit) : 0;
  const reset = formatLongDate(meter.resetsAt);
  return (
    <li>
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="text-sm font-medium text-foreground">{label}</p>
        <p className="text-sm text-muted">
          {unlimited ? "Not included" : `${meter.used} of ${meter.limit}`}
        </p>
      </div>
      <div className="mt-2 h-1.5 overflow-hidden rounded-full bg-track" aria-hidden="true">
        <div className="h-full rounded-full bg-cta" style={{ width: `${Math.round(ratio * 100)}%` }} />
      </div>
      <p className="mt-1.5 text-xs text-muted">
        {period}
        {reset && label !== "Simultaneous generations" ? ` · Resets ${reset}` : ""}
        {!unlimited && meter.remaining === 0 ? " · Limit reached" : ""}
      </p>
    </li>
  );
}

function SecuritySection() {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setDone(false);
    if (newPassword !== confirmPassword) {
      setError("The new passwords don’t match.");
      return;
    }
    setSaving(true);
    try {
      await changePassword(currentPassword, newPassword);
      setDone(true);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not change your password.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className={cardClass}>
      <h3 className="text-sm font-semibold text-foreground">Change password</h3>
      <p className="mt-1 text-sm leading-6 text-muted">
        Use at least 8 characters, including a letter and a number. Existing sessions will need to sign in again when they expire.
      </p>
      <form onSubmit={onSubmit} className="mt-4 grid max-w-md gap-3">
        <label className={fieldLabelClass}>
          Current password
          <input type="password" className={fieldClass} value={currentPassword}
            autoComplete="current-password" disabled={saving} required
            onChange={(event) => setCurrentPassword(event.target.value)} />
        </label>
        <label className={fieldLabelClass}>
          New password
          <input type="password" className={fieldClass} value={newPassword}
            autoComplete="new-password" minLength={8} maxLength={72} disabled={saving} required
            onChange={(event) => setNewPassword(event.target.value)} />
        </label>
        <label className={fieldLabelClass}>
          Confirm new password
          <input type="password" className={fieldClass} value={confirmPassword}
            autoComplete="new-password" minLength={8} maxLength={72} disabled={saving} required
            onChange={(event) => setConfirmPassword(event.target.value)} />
        </label>
        {error && <p role="alert" className="text-sm text-danger-text">{error}</p>}
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" className={actionClass} disabled={saving}>
            {saving ? "Updating…" : "Update password"}
          </Button>
          <span role="status" className="text-sm text-positive">{done ? "Password updated." : ""}</span>
        </div>
      </form>
    </div>
  );
}

function DangerZone() {
  const dialog = useRef<HTMLDialogElement>(null);
  const cancel = useRef<HTMLButtonElement>(null);
  const [password, setPassword] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function closeDialog() {
    setPassword("");
    setError(null);
    dialog.current?.close();
  }

  async function onDelete(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    setError(null);
    try {
      await deleteAccount(password);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not delete your account.");
      setSaving(false);
      return;
    }
    clearSession();
    window.location.replace("/login");
  }

  return (
    <div className="rounded-xl border border-danger-edge bg-danger-surface p-4 sm:p-6">
      <h3 className="text-sm font-semibold text-danger-text">Delete account</h3>
      <p className="mb-4 mt-1 text-sm leading-6 text-muted">
        {isPublicDemo()
          ? "Close your Sapio account and remove saved conversations and account data."
          : "Close your Sapio account and remove saved work, including your conversations, portfolio, theses, journal, and watchlist."}
      </p>
      <Button variant="secondary" className={`${actionClass} border-danger-edge text-danger-text`}
        onClick={(event) => {
          event.currentTarget.focus();
          dialog.current?.showModal();
          cancel.current?.focus();
        }}>
        Delete account
      </Button>
      <dialog ref={dialog} aria-labelledby="delete-title" aria-describedby="delete-description"
        onCancel={(event) => {
          event.preventDefault();
          if (!saving) closeDialog();
        }}
        className="fixed inset-0 m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-md overflow-y-auto rounded-xl border border-edge bg-card p-5 text-foreground backdrop:bg-black/60 sm:p-6">
        <h2 id="delete-title" className="text-lg font-semibold">Delete your account?</h2>
        <p id="delete-description" className="mt-2 text-sm leading-6 text-muted">
          Account deletion is permanent. Enter your password to confirm.
        </p>
        <form onSubmit={onDelete} className="mt-4 grid gap-4">
          <label className={fieldLabelClass}>
            Current password
            <input type="password" className={fieldClass} value={password} autoComplete="current-password"
              disabled={saving} required onChange={(event) => setPassword(event.target.value)} />
          </label>
          {error && <p role="alert" className="text-sm text-danger-text">{error}</p>}
          <div className="flex flex-wrap justify-end gap-2">
            <button ref={cancel} type="button" className={buttonClass("secondary", actionClass)} disabled={saving}
              onClick={closeDialog}>
              Cancel
            </button>
            <button type="submit" disabled={saving || !password}
              className={`${actionClass} rounded-[10px] bg-danger-fill font-semibold text-white hover:bg-danger-hover disabled:opacity-60`}>
              {saving ? "Deleting…" : "Permanently delete"}
            </button>
          </div>
        </form>
      </dialog>
    </div>
  );
}
