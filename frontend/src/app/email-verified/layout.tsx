import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Email verified — Sapio",
  description: "Your Sapio email address is confirmed.",
};

export default function EmailVerifiedLayout({ children }: { children: React.ReactNode }) {
  return children;
}
