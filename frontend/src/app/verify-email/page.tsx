import type { Metadata } from "next";
import { VerifyEmailScreen } from "@/components/auth/verify-email-screen";

export const metadata: Metadata = {
  title: "Verify email — Sapio",
  description: "Confirm your Sapio email address.",
  referrer: "no-referrer",
};

export default function VerifyEmailPage() {
  return <VerifyEmailScreen />;
}
