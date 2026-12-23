import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Set up your plan — Sapio",
  description: "Answer a few questions so Sapio can adapt your plan and learning.",
};

export default function OnboardingLayout({ children }: { children: React.ReactNode }) {
  return children;
}
