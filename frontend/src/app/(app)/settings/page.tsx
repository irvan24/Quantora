"use client";

import { useAuth } from "@/components/auth/auth-provider";
import { SettingsView } from "@/components/settings/settings-view";

export default function SettingsPage() {
  const { user } = useAuth();
  return user ? <SettingsView user={user} /> : null;
}
