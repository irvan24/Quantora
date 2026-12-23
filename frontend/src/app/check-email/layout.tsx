import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Check your email — Sapio",
  description: "Confirm your Sapio email address.",
};

export default function CheckEmailLayout({ children }: { children: React.ReactNode }) {
  return children;
}
