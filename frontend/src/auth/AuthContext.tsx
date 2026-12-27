import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { rawRefreshToken, registerTokenBridge } from '../api/client';
import type { AuthResponse, OnboardingStatusResponse, UserResponse } from '../api/models';
import { authApi, onboardingApi } from '../api/services';

/**
 * In-memory authentication state.
 * Access & refresh tokens are NEVER persisted in localStorage, sessionStorage,
 * IndexedDB, or URLs. Users resume server-saved onboarding after signing in again.
 */
interface SessionState {
  accessToken: string | null;
  refreshToken: string | null;
  user: UserResponse | null;
  onboardingStatus: OnboardingStatusResponse | null;
}

const EMPTY_SESSION: SessionState = {
  accessToken: null,
  refreshToken: null,
  user: null,
  onboardingStatus: null,
};

interface AuthContextValue {
  user: UserResponse | null;
  isAuthenticated: boolean;
  onboardingStatus: OnboardingStatusResponse | null;
  setSessionFromAuth: (auth: AuthResponse) => Promise<OnboardingStatusResponse | null>;
  refreshOnboardingStatus: () => Promise<OnboardingStatusResponse | null>;
  setOnboardingStatus: (status: OnboardingStatusResponse) => void;
  refreshUser: () => Promise<void>;
  logout: () => Promise<void>;
  clearLocalSession: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<SessionState>(EMPTY_SESSION);
  const sessionRef = useRef<SessionState>(EMPTY_SESSION);
  // Incremented on every login/logout so late in-flight responses never restore stale state.
  const generationRef = useRef(0);

  const commitSession = useCallback((next: SessionState) => {
    sessionRef.current = next;
    setSession(next);
  }, []);

  const clearLocalSession = useCallback(() => {
    generationRef.current += 1;
    commitSession(EMPTY_SESSION);
  }, [commitSession]);

  const refreshSession = useCallback(async (expectedGen: number): Promise<string | null> => {
    if (generationRef.current !== expectedGen) {
      return null;
    }
    const rt = sessionRef.current.refreshToken;
    if (!rt) {
      clearLocalSession();
      return null;
    }
    try {
      const refreshed = await rawRefreshToken(rt);
      if (generationRef.current !== expectedGen) {
        return null;
      }
      commitSession({
        ...sessionRef.current,
        accessToken: refreshed.accessToken,
        refreshToken: refreshed.refreshToken,
        user: refreshed.user,
      });
      return refreshed.accessToken;
    } catch {
      if (generationRef.current === expectedGen) {
        clearLocalSession();
      }
      return null;
    }
  }, [clearLocalSession, commitSession]);

  useEffect(() => {
    registerTokenBridge({
      getAccessToken: () => sessionRef.current.accessToken,
      getGeneration: () => generationRef.current,
      refreshSession,
    });
    return () => registerTokenBridge(null);
  }, [refreshSession]);

  const refreshOnboardingStatus = useCallback(async (): Promise<OnboardingStatusResponse | null> => {
    const gen = generationRef.current;
    if (!sessionRef.current.accessToken) return null;
    try {
      const status = await onboardingApi.status();
      if (generationRef.current !== gen) return null;
      commitSession({ ...sessionRef.current, onboardingStatus: status });
      return status;
    } catch {
      return null;
    }
  }, [commitSession]);

  const setSessionFromAuth = useCallback(
    async (auth: AuthResponse): Promise<OnboardingStatusResponse | null> => {
      generationRef.current += 1;
      const gen = generationRef.current;
      commitSession({
        accessToken: auth.accessToken,
        refreshToken: auth.refreshToken,
        user: auth.user,
        onboardingStatus: null,
      });
      try {
        const status = await onboardingApi.status();
        if (generationRef.current !== gen) return null;
        commitSession({ ...sessionRef.current, onboardingStatus: status });
        return status;
      } catch {
        return null;
      }
    },
    [commitSession]
  );

  const setOnboardingStatus = useCallback(
    (status: OnboardingStatusResponse) => {
      commitSession({ ...sessionRef.current, onboardingStatus: status });
    },
    [commitSession]
  );

  const refreshUser = useCallback(async () => {
    const gen = generationRef.current;
    if (!sessionRef.current.accessToken) return;
    try {
      const fresh = await authApi.me();
      if (generationRef.current !== gen) return;
      commitSession({ ...sessionRef.current, user: fresh });
    } catch {
      // Ignore transient focus-refresh failures safely.
    }
  }, [commitSession]);

  useEffect(() => {
    const onFocus = () => {
      if (sessionRef.current.user && !sessionRef.current.user.emailVerified) {
        refreshUser();
      }
    };
    window.addEventListener('focus', onFocus);
    return () => window.removeEventListener('focus', onFocus);
  }, [refreshUser]);

  const logout = useCallback(async () => {
    const rt = sessionRef.current.refreshToken;
    clearLocalSession();
    if (rt) {
      try {
        await authApi.logout(rt);
      } catch {
        // Local state is already cleared; swallow logout network error safely.
      }
    }
  }, [clearLocalSession]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user: session.user,
      isAuthenticated: Boolean(session.accessToken && session.user),
      onboardingStatus: session.onboardingStatus,
      setSessionFromAuth,
      refreshOnboardingStatus,
      setOnboardingStatus,
      refreshUser,
      logout,
      clearLocalSession,
    }),
    [session, setSessionFromAuth, refreshOnboardingStatus, setOnboardingStatus, refreshUser, logout, clearLocalSession]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}

/**
 * Maps backend-reported onboarding status to the exact next incomplete step.
 * Never fabricates completion state or treats a missing status as completed.
 */
export function resolveOnboardingRoute(status: OnboardingStatusResponse | null | undefined): string {
  if (!status) return '/onboarding/welcome';
  if (status.onboardingCompleted) return '/overview';
  const pending = status.pendingSections ?? [];
  if (pending.includes('PERSONAL_INFO')) return '/onboarding/personal';
  if (pending.includes('EDUCATION')) return '/onboarding/education';
  if (pending.includes('SKILLS')) return '/onboarding/skills';
  if (pending.includes('JOB_PREFERENCES')) return '/onboarding/preferences';
  if (pending.includes('RESUME')) return '/onboarding/resume';
  return '/onboarding/review';
}
