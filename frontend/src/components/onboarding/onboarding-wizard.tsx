"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { OptionCard, OptionChip } from "@/components/onboarding/option-card";
import { useAuth } from "@/components/auth/auth-provider";
import { ProgressBar } from "@/components/learn/boardui-learn";
import { Button, buttonClass } from "@/components/ui/button";
import { patchSessionUser } from "@/lib/auth";
import {
  APPROACH_OPTIONS,
  CONTRIB_OPTIONS,
  DEBT_OPTIONS,
  EXPERIENCE_OPTIONS,
  GOAL_OPTIONS,
  HORIZON_OPTIONS,
  KNOWLEDGE_OPTIONS,
  PERIOD_OPTIONS,
  QUESTION_COUNT,
  RISK_OPTIONS,
  SAVINGS_OPTIONS,
  answersFromResponse,
  canContinue,
  emptyAnswers,
  getOnboarding,
  resumeStep,
  saveOnboarding,
  summaryLabels,
  toggleKnowledge,
  type OnboardingAnswers,
} from "@/lib/onboarding";

type OnboardingWizardProps = {
  firstName: string;
};

const actionClass = "inline-flex min-h-10 items-center justify-center px-4 text-sm";

export function OnboardingWizard({ firstName }: OnboardingWizardProps) {
  const router = useRouter();
  const { updateUser, logout } = useAuth();
  const [step, setStep] = useState(0);
  const [answers, setAnswers] = useState<OnboardingAnswers>(emptyAnswers);
  const [whyOpen, setWhyOpen] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const leaveToLogin = useCallback(async () => {
    await logout();
    router.replace("/login");
  }, [logout, router]);

  const handleAuthError = useCallback(
    async (err: unknown, fallback: string) => {
      const message = err instanceof Error ? err.message : fallback;
      if (message === "Unauthorized") {
        await leaveToLogin();
        return true;
      }
      setError(message);
      return false;
    },
    [leaveToLogin]
  );

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const profile = await getOnboarding();
        if (cancelled) {
          return;
        }
        updateUser({ onboardingCompleted: profile.completed });
        const nextAnswers = answersFromResponse(profile);
        setAnswers(nextAnswers);
        setStep(resumeStep(nextAnswers, profile.completed));
      } catch (err) {
        if (!cancelled) {
          await handleAuthError(err, "Could not load your answers.");
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [handleAuthError, updateUser]);

  const goNext = useCallback(async () => {
    if (!canContinue(step, answers) || saving) {
      return;
    }
    setError(null);
    setSaving(true);
    try {
      if (step >= 1) {
        await saveOnboarding(answers);
      }
      setStep((current) => Math.min(current + 1, 8));
    } catch (err) {
      await handleAuthError(err, "Could not save your answers.");
    } finally {
      setSaving(false);
    }
  }, [answers, handleAuthError, saving, step]);

  const goBack = useCallback(() => {
    setError(null);
    setStep((current) => Math.max(current - 1, 0));
  }, []);

  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (event.key === "Enter" && canContinue(step, answers)) {
        const target = event.target;
        if (target instanceof HTMLElement && (target.tagName === "TEXTAREA" || target.tagName === "BUTTON" || target.tagName === "A")) {
          return;
        }
        event.preventDefault();
        void goNext();
      }
      if (event.key === "Escape" && step > 0 && step < 8) {
        goBack();
      }
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [answers, goBack, goNext, step]);

  function patch(partial: Partial<OnboardingAnswers>) {
    setAnswers((current) => ({ ...current, ...partial }));
  }

  const inQuestions = step >= 1 && step <= QUESTION_COUNT;
  const progress = step === 8 ? QUESTION_COUNT : Math.max(step, 0);
  const stepLabel =
    inQuestions ? `Step ${step} of ${QUESTION_COUNT}` : step === 8 ? "Setup complete" : "About 2 minutes";
  const readyToContinue = inQuestions && canContinue(step, answers);
  const labels = summaryLabels(answers);

  async function goToDashboard() {
    setError(null);
    setSaving(true);
    try {
      const profile = await saveOnboarding(answers);
      if (!profile.completed) {
        setError("Some answers are still missing. Complete them before opening your dashboard.");
        setStep(resumeStep(answersFromResponse(profile), false));
        setSaving(false);
        return;
      }
      patchSessionUser({ onboardingCompleted: true });
      window.location.replace(process.env.NEXT_PUBLIC_SAPIO_PUBLIC_DEMO === "true" ? "/sapio-ai" : "/home");
    } catch (err) {
      await handleAuthError(err, "Could not save your plan.");
      setSaving(false);
    }
  }

  if (loading) {
    return <div className="sapio-app sapio-onboarding min-h-screen bg-app-background" />;
  }

  return (
    <div className="sapio-app sapio-onboarding flex min-h-screen flex-col bg-app-background text-foreground">
      <header className="sticky top-0 z-10 border-b border-hairline bg-app-background">
        <div className="mx-auto flex max-w-[720px] items-center gap-4 px-4 py-4 sm:px-8">
          <span className="text-[17px] font-extrabold tracking-tight text-foreground">Sapio</span>
          <div className="ml-auto flex items-center gap-3 text-sm text-muted">
            <span>{stepLabel}</span>
            <Button variant="quiet" className={`${actionClass} min-h-9 px-3`} onClick={() => void leaveToLogin()}>
              Sign out
            </Button>
          </div>
        </div>
        {inQuestions || step === 8 ? (
          <div className="mx-auto max-w-[720px] px-4 pb-3 sm:px-8">
            <ProgressBar
              value={progress}
              maxValue={QUESTION_COUNT}
              aria-label="Onboarding progress"
              valueLabel={`${progress} of ${QUESTION_COUNT}`}
            />
          </div>
        ) : null}
      </header>

      <main className="flex flex-1 flex-col px-4 sm:px-8">
        <div className={`mx-auto w-full max-w-[720px] flex-1 py-10 sm:py-14 ${inQuestions ? "pb-24" : ""}`}>
          {step === 0 ? <WelcomeStep firstName={firstName} onStart={() => setStep(1)} /> : null}
          {step === 1 ? (
            <Question title="What are you investing for?" subtitle="Choose the goal that feels closest today.">
              <div role="radiogroup" aria-label="Investment goal" className="flex flex-col gap-2.5">
                {GOAL_OPTIONS.map((option) => (
                  <OptionCard
                    key={option.value}
                    selected={answers.goal === option.value}
                    title={option.title}
                    subtitle={option.subtitle}
                    onClick={() => patch({ goal: option.value })}
                  />
                ))}
              </div>
            </Question>
          ) : null}
          {step === 2 ? (
            <Question
              title="When might you need this money?"
              subtitle="Your time horizon is how long this money can stay invested."
            >
              <div role="radiogroup" aria-label="Time horizon" className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
                {HORIZON_OPTIONS.map((option) => (
                  <OptionCard
                    key={option.value}
                    compact
                    selected={answers.timeHorizon === option.value}
                    title={option.label}
                    muted={option.muted}
                    onClick={() => patch({ timeHorizon: option.value })}
                  />
                ))}
              </div>
            </Question>
          ) : null}
          {step === 3 ? (
            <Question title="Before investing, where are you today?" subtitle="Two short questions. Nothing here is judged.">
              <fieldset>
                <legend className="text-sm font-semibold text-foreground">
                  Do you have money set aside for unexpected expenses?
                </legend>
                <div role="radiogroup" aria-label="Emergency savings" className="mt-3 flex flex-wrap gap-2">
                  {SAVINGS_OPTIONS.map((option) => (
                    <OptionChip
                      key={option.value}
                      selected={answers.emergencyFund === option.value}
                      label={option.label}
                      muted={option.muted}
                      onClick={() => patch({ emergencyFund: option.value })}
                    />
                  ))}
                </div>
              </fieldset>
              <fieldset className="mt-8 border-t border-hairline pt-8">
                <legend className="text-sm font-semibold text-foreground">Do you currently have high-interest debt?</legend>
                <div role="radiogroup" aria-label="High-interest debt" className="mt-3 flex flex-wrap gap-2">
                  {DEBT_OPTIONS.map((option) => (
                    <OptionChip
                      key={option.value}
                      selected={answers.highInterestDebt === option.value}
                      label={option.label}
                      muted={option.muted}
                      onClick={() => patch({ highInterestDebt: option.value })}
                    />
                  ))}
                </div>
              </fieldset>
              <button
                type="button"
                className="mt-6 text-sm font-medium text-link hover:text-link-hover"
                aria-expanded={whyOpen}
                onClick={() => setWhyOpen((open) => !open)}
              >
                Why does this matter?
              </button>
              {whyOpen ? (
                <p className="mt-3 max-w-[56ch] text-sm leading-6 text-muted">
                  Money you might need soon is hard to keep invested, and costly debt can work against you. This only
                  helps Sapio choose what to teach first. It never blocks you from continuing.
                </p>
              ) : null}
            </Question>
          ) : null}
          {step === 4 ? (
            <Question title="How do you plan to invest?" subtitle="You can change this later.">
              <div role="radiogroup" aria-label="Contribution plan" className="flex flex-col gap-2.5">
                {CONTRIB_OPTIONS.map((option) => (
                  <OptionCard
                    key={option.value}
                    selected={answers.contributionPlan === option.value}
                    title={option.title}
                    subtitle={option.subtitle}
                    onClick={() =>
                      patch({
                        contributionPlan: option.value,
                        amountSkipped: option.value === "REGULARLY" ? answers.amountSkipped : false,
                      })
                    }
                  />
                ))}
              </div>
              {answers.contributionPlan === "REGULARLY" && !answers.amountSkipped ? (
                <div className="mt-8 border-t border-hairline pt-8">
                  <label htmlFor="onboarding-amount" className="text-sm font-semibold text-foreground">
                    How much would you like to invest?
                  </label>
                  <div className="mt-3 flex flex-wrap items-center gap-2">
                    <div className="flex h-11 items-center gap-2 rounded-[10px] border border-edge bg-input px-3.5 focus-within:border-outline-accent">
                      <span className="text-sm text-muted">€</span>
                      <input
                        id="onboarding-amount"
                        value={answers.monthlyContribution}
                        onChange={(event) =>
                          patch({ monthlyContribution: event.target.value.replace(/[^0-9]/g, "") })
                        }
                        className="w-24 bg-transparent text-[14.5px] font-medium text-foreground outline-none"
                        inputMode="numeric"
                      />
                    </div>
                    <div role="radiogroup" aria-label="Contribution period" className="flex flex-wrap gap-2">
                      {PERIOD_OPTIONS.map((option) => (
                        <OptionChip
                          key={option.value}
                          selected={answers.contributionPeriod === option.value}
                          label={option.label}
                          onClick={() => patch({ contributionPeriod: option.value })}
                        />
                      ))}
                    </div>
                  </div>
                  <div className="mt-3 flex flex-wrap items-center gap-3">
                    <p className="text-sm text-muted">This is a target. You can change it later.</p>
                    <button
                      type="button"
                      className="ml-auto text-sm font-medium text-muted hover:text-foreground"
                      onClick={() => patch({ amountSkipped: true })}
                    >
                      Skip for now
                    </button>
                  </div>
                </div>
              ) : null}
            </Question>
          ) : null}
          {step === 5 ? (
            <Question title="Imagine you invested €10,000.">
              <div className="rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7">
                <p className="text-sm text-muted">A few months later</p>
                <dl className="mt-4 grid gap-4 sm:grid-cols-3">
                  <div>
                    <dt className="text-[13px] text-muted">You invested</dt>
                    <dd className="mt-1 text-xl tracking-tight text-foreground">€10,000</dd>
                  </div>
                  <div>
                    <dt className="text-[13px] text-muted">Now worth</dt>
                    <dd className="mt-1 text-xl tracking-tight text-foreground">€7,500</dd>
                  </div>
                  <div>
                    <dt className="text-[13px] text-muted">Change</dt>
                    <dd className="mt-1 text-xl tracking-tight text-negative">−25%</dd>
                  </div>
                </dl>
              </div>
              <p className="mt-8 text-sm font-semibold text-foreground">How would you most likely react?</p>
              <div role="radiogroup" aria-label="Reaction to a loss" className="mt-3 flex flex-col gap-2.5">
                {RISK_OPTIONS.map((option) => (
                  <OptionCard
                    key={option.value}
                    compact
                    selected={answers.riskReaction === option.value}
                    title={option.title}
                    subtitle={option.subtitle}
                    onClick={() => patch({ riskReaction: option.value })}
                  />
                ))}
              </div>
            </Question>
          ) : null}
          {step === 6 ? (
            <Question title="How familiar are you with investing?">
              <div role="radiogroup" aria-label="Investing experience" className="flex flex-col gap-2.5">
                {EXPERIENCE_OPTIONS.map((option) => (
                  <OptionCard
                    key={option.value}
                    compact
                    selected={answers.experience === option.value}
                    title={option.title}
                    subtitle={option.subtitle}
                    onClick={() => patch({ experience: option.value })}
                  />
                ))}
              </div>
              {answers.experience ? (
                <div className="mt-8 border-t border-hairline pt-8">
                  <div className="flex flex-wrap items-baseline gap-2">
                    <p className="text-sm font-semibold text-foreground">What do you already understand?</p>
                    <p className="text-sm text-muted">Optional</p>
                  </div>
                  <div role="group" aria-label="Investment knowledge" className="mt-3 flex flex-wrap gap-2">
                    {KNOWLEDGE_OPTIONS.map((option) => (
                      <OptionChip
                        key={option.value}
                        multi
                        selected={answers.knowledge.includes(option.value)}
                        label={option.label}
                        muted={option.muted}
                        onClick={() => patch({ knowledge: toggleKnowledge(answers.knowledge, option.value) })}
                      />
                    ))}
                  </div>
                </div>
              ) : null}
            </Question>
          ) : null}
          {step === 7 ? (
            <Question title="What sounds most like you today?" subtitle="There is no better answer here.">
              <div role="radiogroup" aria-label="Investing approach" className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
                {APPROACH_OPTIONS.map((option) => (
                  <OptionCard
                    key={option.value}
                    selected={answers.approach === option.value}
                    title={option.title}
                    subtitle={option.subtitle}
                    onClick={() => patch({ approach: option.value })}
                  />
                ))}
              </div>
            </Question>
          ) : null}
          {step === 8 ? (
            <PlanSummary
              labels={labels}
              saving={saving}
              onDashboard={() => void goToDashboard()}
              onReview={() => setStep(1)}
            />
          ) : null}

          {error ? (
            <p role="alert" className="mt-6 text-sm leading-6 text-danger-text">
              {error}
            </p>
          ) : null}
        </div>
      </main>

      {inQuestions ? (
        <footer className="sticky bottom-0 border-t border-hairline bg-app-background">
          <div className="mx-auto flex max-w-[720px] items-center gap-3 px-4 py-4 sm:px-8">
            <Button variant="secondary" className={actionClass} onClick={goBack}>
              Back
            </Button>
            <Button
              variant="primary"
              className={`${actionClass} ml-auto`}
              disabled={!readyToContinue || saving}
              onClick={() => void goNext()}
            >
              {saving ? "Saving…" : step === QUESTION_COUNT ? "See my plan" : "Continue"}
            </Button>
          </div>
        </footer>
      ) : null}
    </div>
  );
}

function Question({
  title,
  subtitle,
  children,
}: {
  title: string;
  subtitle?: string;
  children: React.ReactNode;
}) {
  return (
    <div>
      <h1 className="text-[34px] font-light leading-[1.15] tracking-[-0.02em] text-foreground">{title}</h1>
      {subtitle ? <p className="mt-2 max-w-[52ch] text-sm leading-6 text-muted">{subtitle}</p> : null}
      <div className="mt-8">{children}</div>
    </div>
  );
}

function WelcomeStep({ firstName, onStart }: { firstName: string; onStart: () => void }) {
  return (
    <div>
      <h1 className="text-[34px] font-light leading-[1.15] tracking-[-0.02em] text-foreground">
        Welcome, {firstName.trim() || "there"}
      </h1>
      <p className="mt-2 max-w-[52ch] text-sm leading-6 text-muted">
        A few questions will help Sapio adapt your plan, learning, and research. You can change everything later.
      </p>
      <div className="mt-8">
        <Button variant="primary" className={actionClass} onClick={onStart}>
          Get started
        </Button>
      </div>
    </div>
  );
}

function PlanSummary({
  labels,
  saving,
  onDashboard,
  onReview,
}: {
  labels: ReturnType<typeof summaryLabels>;
  saving: boolean;
  onDashboard: () => void;
  onReview: () => void;
}) {
  return (
    <div>
      <h1 className="text-[34px] font-light leading-[1.15] tracking-[-0.02em] text-foreground">Your starting plan</h1>
      <p className="mt-2 text-sm leading-6 text-muted">Here is what we understand so far.</p>

      <section className="mt-8 rounded-2xl border border-hairline bg-card px-5 py-5 sm:px-7">
        <h2 className="text-[17px] font-semibold text-foreground">Your investment plan</h2>
        <dl className="mt-4 divide-y divide-foreground/5">
          <SummaryRow label="Goal" value={labels.goal} />
          <SummaryRow label="Time horizon" value={labels.horizon} />
          <SummaryRow label="Contribution" value={labels.contribution} />
          <SummaryRow label="Experience" value={labels.experience} />
          <SummaryRow label="Approach" value={labels.approach} />
        </dl>
      </section>

      <p className="mt-4 text-sm leading-6 text-muted">
        Target allocation and personal rules stay with you. You will define them later, once you have learned enough to
        decide.
      </p>

      <section className="mt-8">
        <h2 className="text-[17px] font-semibold text-foreground">A good place to start</h2>
        <ul className="mt-4 divide-y divide-hairline rounded-2xl border border-hairline bg-card">
          <LessonRow title="Risk & return" body="Understand why investments move and what risk really means." />
          <LessonRow title="Diversification" body="Learn why spreading investments can reduce certain risks." />
          <LessonRow title="What is an ETF?" body="Understand one of the simplest ways to own many investments at once." />
        </ul>
      </section>

      <div className="mt-8 flex flex-wrap items-center gap-3">
        <Button variant="primary" className={actionClass} disabled={saving} onClick={onDashboard}>
          {saving ? "Saving…" : "Go to dashboard"}
        </Button>
        <Link href="/learn" className={buttonClass("secondary", actionClass)}>
          Start learning
        </Link>
        <button type="button" onClick={onReview} className="ml-auto text-sm font-medium text-muted hover:text-foreground">
          Review answers
        </button>
      </div>
    </div>
  );
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex flex-col gap-1 py-3 sm:flex-row sm:items-baseline sm:gap-6">
      <dt className="w-[130px] shrink-0 text-[13px] text-muted">{label}</dt>
      <dd className="text-sm text-foreground">{value}</dd>
    </div>
  );
}

function LessonRow({ title, body }: { title: string; body: string }) {
  return (
    <li className="px-5 py-4 sm:px-7">
      <p className="text-sm font-semibold text-foreground">{title}</p>
      <p className="mt-1 text-sm leading-6 text-muted">{body}</p>
    </li>
  );
}
