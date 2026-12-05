import type { Metadata } from "next";
import { AuthScreen } from "@/components/auth/auth-screen";

export const metadata: Metadata = {
  title: "Create your account — Sapio",
  description: "Start researching with more clarity.",
};

export default function SignupPage() {
  return <AuthScreen mode="signup" />;
}
