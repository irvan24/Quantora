import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Forgot password — Sapio",
  description: "Reset your Sapio password.",
};

export default function ForgotPasswordLayout({ children }: { children: React.ReactNode }) {
  return children;
}
