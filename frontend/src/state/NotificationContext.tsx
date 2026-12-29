import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import type { NotificationItem } from '../api/models';
import { notificationsApi } from '../api/services';
import { useAuth } from '../auth/AuthContext';

interface NotificationContextValue {
  unreadCount: number;
  recent: NotificationItem[];
  loadingRecent: boolean;
  version: number;
  refreshUnreadCount: () => Promise<void>;
  refreshRecent: () => Promise<void>;
  markAsRead: (id: string) => Promise<{ ok: boolean }>;
  markAllAsRead: () => Promise<{ ok: boolean }>;
}

const NotificationContext = createContext<NotificationContextValue | null>(null);

export function NotificationProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated, user } = useAuth();
  const [unreadCount, setUnreadCount] = useState(0);
  const [recent, setRecent] = useState<NotificationItem[]>([]);
  const [loadingRecent, setLoadingRecent] = useState(false);
  const [version, setVersion] = useState(0);

  const generationRef = useRef(0);
  const sessionKeyRef = useRef<string | null>(null);

  const refreshUnreadCount = useCallback(async () => {
    if (!isAuthenticated) return;
    const gen = generationRef.current;
    try {
      const res = await notificationsApi.unreadCount();
      if (gen !== generationRef.current) return;
      setUnreadCount(Math.max(0, Number(res.unreadCount ?? 0)));
    } catch {
      // Never reset unread count on transient API failure.
    }
  }, [isAuthenticated]);

  const refreshRecent = useCallback(async () => {
    if (!isAuthenticated) return;
    const gen = generationRef.current;
    setLoadingRecent(true);
    try {
      const [page, countRes] = await Promise.all([
        notificationsApi.list(5),
        notificationsApi.unreadCount().catch(() => null),
      ]);
      if (gen !== generationRef.current) return;
      setRecent((page.content ?? []).slice(0, 5));
      if (countRes) {
        setUnreadCount(Math.max(0, Number(countRes.unreadCount ?? 0)));
      }
    } catch {
      // Preserve prior state on failure.
    } finally {
      if (gen === generationRef.current) setLoadingRecent(false);
    }
  }, [isAuthenticated]);

  // Clear all user-specific notification state on logout or account switch.
  useEffect(() => {
    const nextKey = isAuthenticated ? (user?.id ?? 'authed') : null;
    if (sessionKeyRef.current !== nextKey) {
      sessionKeyRef.current = nextKey;
      generationRef.current += 1;
      setUnreadCount(0);
      setRecent([]);
      setLoadingRecent(false);
      setVersion((v) => v + 1);
      if (nextKey) {
        void refreshUnreadCount();
      }
    }
  }, [isAuthenticated, user?.id, refreshUnreadCount]);

  // Refresh unread count gently on window focus when tab is visible.
  useEffect(() => {
    if (!isAuthenticated) return;
    const onFocus = () => {
      if (document.visibilityState === 'visible') {
        void refreshUnreadCount();
      }
    };
    window.addEventListener('focus', onFocus);
    document.addEventListener('visibilitychange', onFocus);
    return () => {
      window.removeEventListener('focus', onFocus);
      document.removeEventListener('visibilitychange', onFocus);
    };
  }, [isAuthenticated, refreshUnreadCount]);

  const markAsRead = useCallback(async (id: string) => {
    if (!isAuthenticated) return { ok: false };
    const gen = generationRef.current;
    const prevRecent = recent;
    const targetWasUnread = prevRecent.some((n) => n.id === id && !n.read);

    // Optimistic update
    setRecent((items) => items.map((n) => (n.id === id ? { ...n, read: true } : n)));
    if (targetWasUnread) {
      setUnreadCount((c) => Math.max(0, c - 1));
    }

    try {
      const updated = await notificationsApi.markRead(id);
      if (gen !== generationRef.current) return { ok: false };
      setRecent((items) => items.map((n) => (n.id === id ? { ...n, ...updated } : n)));
      setVersion((v) => v + 1);
      void refreshUnreadCount();
      return { ok: true };
    } catch {
      if (gen !== generationRef.current) return { ok: false };
      // Rollback on failure
      setRecent(prevRecent);
      if (targetWasUnread) {
        setUnreadCount((c) => c + 1);
      }
      return { ok: false };
    }
  }, [isAuthenticated, recent, refreshUnreadCount]);

  const markAllAsRead = useCallback(async () => {
    if (!isAuthenticated) return { ok: false };
    const gen = generationRef.current;
    const prevCount = unreadCount;
    const prevRecent = recent;

    setUnreadCount(0);
    setRecent((items) => items.map((n) => ({ ...n, read: true })));
    try {
      await notificationsApi.markAllRead();
      if (gen !== generationRef.current) return { ok: false };
      setVersion((v) => v + 1);
      return { ok: true };
    } catch {
      if (gen !== generationRef.current) return { ok: false };
      setUnreadCount(prevCount);
      setRecent(prevRecent);
      return { ok: false };
    }
  }, [isAuthenticated, unreadCount, recent]);

  return (
    <NotificationContext.Provider
      value={{
        unreadCount,
        recent,
        loadingRecent,
        version,
        refreshUnreadCount,
        refreshRecent,
        markAsRead,
        markAllAsRead,
      }}
    >
      {children}
    </NotificationContext.Provider>
  );
}

export function useNotifications(): NotificationContextValue {
  const ctx = useContext(NotificationContext);
  if (!ctx) {
    throw new Error('useNotifications must be used inside NotificationProvider.');
  }
  return ctx;
}
