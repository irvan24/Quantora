"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { OnboardingWizard } from "@/components/onboarding/onboarding-wizard";
import { useAuth } from "@/components/auth/auth-provider";

export default function OnboardingPage() {
  const router = useRouter();
  const { user, ready } = useAuth();

  useEffect(() => {
    if (!ready) {
      return;
    }
    if (!user) {
      router.replace("/login");
      return;
    }
    if (user.emailVerified === false) {
      router.replace("/check-email");
      return;
    }
    if (user.onboardingCompleted) {
      router.replace(process.env.NEXT_PUBLIC_SAPIO_PUBLIC_DEMO === "true" ? "/sapio-ai" : "/home");
    }
  }, [ready, user, router]);

  if (!ready || !user || user.emailVerified === false || user.onboardingCompleted) {
    return <div className="sapio-app sapio-onboarding min-h-screen bg-app-background" />;
  }

  return <OnboardingWizard firstName={user.firstName} />;
}
