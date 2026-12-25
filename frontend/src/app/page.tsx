"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { useAuth } from "@/components/auth/auth-provider";
import { postAuthPath } from "@/lib/auth";
import { isPublicDemo } from "@/lib/demo";

export default function RootPage() {
  const router = useRouter();
  const { user, ready } = useAuth();

  useEffect(() => {
    if (!ready) {
      return;
    }
    if (isPublicDemo()) {
      router.replace("/sapio-ai");
      return;
    }
    router.replace(user ? postAuthPath(user) : "/login");
  }, [ready, user, router]);

  return <div className="min-h-screen bg-background" />;
}
