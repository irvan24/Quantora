"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import {
  type AuthUser,
  fetchCurrentUser,
  login as loginRequest,
  logout as logoutRequest,
  patchSessionUser,
  readSession,
  register as registerRequest,
  startDemoSession,
  writeSession,
} from "@/lib/auth";
import { isPublicDemo } from "@/lib/demo";

type AuthContextValue = {
  user: AuthUser | null;
  ready: boolean;
  login: (email: string, password: string) => Promise<AuthUser>;
  register: (input: {
    firstName: string;
    email: string;
    password: string;
    termsAccepted: boolean;
  }) => Promise<AuthUser>;
  logout: () => Promise<void>;
  updateUser: (patch: Partial<AuthUser>) => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        if (!readSession()) {
          if (isPublicDemo()) {
            try {
              const remote = await fetchCurrentUser();
              writeSession({ accessToken: "", refreshToken: "", user: remote });
              if (!cancelled) {
                setUser(remote);
              }
              return;
            } catch {
              const guest = await startDemoSession();
              if (!cancelled) setUser(guest);
              return;
            }
          }
          return;
        }
        const remote = await fetchCurrentUser();
        if (!cancelled) {
          setUser(patchSessionUser(remote) ?? remote);
        }
      } catch {
        if (cancelled) return;
        if (isPublicDemo()) {
          try {
            const guest = await startDemoSession();
            if (!cancelled) setUser(guest);
            return;
          } catch {
            if (!cancelled) setUser(null);
            return;
          }
        }
        setUser(readSession()?.user ?? null);
      } finally {
        if (!cancelled) {
          setReady(true);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  // A second tab can replace the credentials used by apiResponse. Drop account-scoped
  // views (including drafts and live streams) before letting the new session use them.
  useEffect(() => {
    if (!ready) return;
    function onSessionChange() {
      if (readSession()?.user.id !== user?.id) window.location.reload();
    }
    window.addEventListener("storage", onSessionChange);
    return () => window.removeEventListener("storage", onSessionChange);
  }, [ready, user?.id]);

  // The actions only use setters, so they keep one identity for the whole session. Effects can
  // then depend on them without re-running each time the user object changes.
  const login = useCallback<AuthContextValue["login"]>(async (email, password) => {
    const nextUser = await loginRequest(email, password);
    setUser(nextUser);
    return nextUser;
  }, []);
  const register = useCallback<AuthContextValue["register"]>(async (input) => {
    const nextUser = await registerRequest(input);
    setUser(nextUser);
    return nextUser;
  }, []);
  const logout = useCallback(async () => {
    await logoutRequest();
    setUser(null);
  }, []);
  const updateUser = useCallback((patch: Partial<AuthUser>) => {
    const nextUser = patchSessionUser(patch);
    if (nextUser) {
      setUser(nextUser);
    }
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({ user, ready, login, register, logout, updateUser }),
    [user, ready, login, register, logout, updateUser]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used within AuthProvider");
  }
  return context;
}
