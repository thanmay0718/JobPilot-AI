import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { ApiError } from '../api/client';
import { savedJobsApi } from '../api/services';
import { useAuth } from '../auth/AuthContext';

interface SavedJobsContextValue {
  /** Authoritative per-job saved state synchronized across all views. */
  savedIds: Set<string>;
  /** Set of jobIds currently undergoing a save/unsave mutation. */
  busyIds: Set<string>;
  /** Monotonic counter incremented whenever a mutation succeeds (triggers page reloads where needed). */
  version: number;
  isSaved: (jobId: string) => boolean;
  /** Bounded bulk lookup (chunks of <= 100) to hydrate bookmark state for visible job IDs without N+1 or unbounded list(200). */
  syncStatusForJobIds: (jobIds: string[]) => Promise<void>;
  /** Per-job optimistic toggle with isolated rollback and stale-session protection. */
  toggleSave: (jobId: string) => Promise<{ saved: boolean; ok: boolean; error?: string }>;
  removeSaved: (jobId: string) => Promise<{ ok: boolean; error?: string }>;
  markKnownSaved: (jobIds: string[]) => void;
}

const SavedJobsContext = createContext<SavedJobsContextValue | null>(null);

export function SavedJobsProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated, user } = useAuth();
  const [savedIds, setSavedIds] = useState<Set<string>>(new Set());
  const [busyIds, setBusyIds] = useState<Set<string>>(new Set());
  const [version, setVersion] = useState(0);

  const savedIdsRef = useRef<Set<string>>(new Set());
  const busyRef = useRef<Set<string>>(new Set());
  const mutationVersionRef = useRef<Map<string, number>>(new Map());
  const generationRef = useRef(0);
  const sessionKeyRef = useRef<string | null>(null);

  const commitSavedIds = useCallback((updater: (prev: Set<string>) => Set<string>) => {
    setSavedIds((prev) => {
      const next = updater(prev);
      savedIdsRef.current = next;
      return next;
    });
  }, []);

  // Strictly invalidate all in-flight responses and clear state on logout or user switch.
  useEffect(() => {
    const nextKey = isAuthenticated ? (user?.id ?? 'authed') : null;
    if (sessionKeyRef.current !== nextKey) {
      sessionKeyRef.current = nextKey;
      generationRef.current += 1;
      savedIdsRef.current = new Set();
      setSavedIds(new Set());
      busyRef.current.clear();
      mutationVersionRef.current.clear();
      setBusyIds(new Set());
      setVersion((v) => v + 1);
    }
  }, [isAuthenticated, user?.id]);

  const setBusy = useCallback((jobId: string, active: boolean) => {
    if (active) busyRef.current.add(jobId);
    else busyRef.current.delete(jobId);
    setBusyIds(new Set(busyRef.current));
  }, []);

  const markKnownSaved = useCallback(
    (jobIds: string[]) => {
      if (jobIds.length === 0) return;
      commitSavedIds((prev) => {
        const next = new Set(prev);
        for (const id of jobIds) {
          if (!busyRef.current.has(id)) next.add(id);
        }
        return next;
      });
    },
    [commitSavedIds]
  );

  const syncStatusForJobIds = useCallback(
    async (jobIds: string[]) => {
      if (!isAuthenticated || jobIds.length === 0) return;
      const gen = generationRef.current;
      const unique = Array.from(new Set(jobIds.filter(Boolean)));
      for (let i = 0; i < unique.length; i += 100) {
        const chunk = unique.slice(i, i + 100);
        // Capture per-job mutation version BEFORE the request starts so a stale bulk
        // response can never overwrite a save/unsave that completed while in flight.
        const versionSnapshot = new Map<string, number>();
        for (const id of chunk) {
          versionSnapshot.set(id, mutationVersionRef.current.get(id) ?? 0);
        }
        try {
          const found = await savedJobsApi.lookupStatus(chunk);
          if (gen !== generationRef.current) return; // Ignore stale previous-session response.
          const foundSet = new Set(found);
          commitSavedIds((prev) => {
            const next = new Set(prev);
            for (const id of chunk) {
              if (busyRef.current.has(id)) continue;
              const startedVer = versionSnapshot.get(id) ?? 0;
              const currentVer = mutationVersionRef.current.get(id) ?? 0;
              if (currentVer !== startedVer) continue; // Discard stale status for mutated job.
              if (foundSet.has(id)) next.add(id);
              else next.delete(id);
            }
            return next;
          });
        } catch {
          // Non-fatal: keep existing optimistic/cached values.
        }
      }
    },
    [isAuthenticated, commitSavedIds]
  );

  const toggleSave = useCallback(
    async (jobId: string): Promise<{ saved: boolean; ok: boolean; error?: string }> => {
      if (!isAuthenticated || busyRef.current.has(jobId)) {
        return { saved: savedIdsRef.current.has(jobId), ok: false };
      }
      const gen = generationRef.current;
      const wasSaved = savedIdsRef.current.has(jobId);
      mutationVersionRef.current.set(jobId, (mutationVersionRef.current.get(jobId) ?? 0) + 1);
      setBusy(jobId, true);

      // Optimistic update scoped strictly to jobId.
      commitSavedIds((prev) => {
        const next = new Set(prev);
        if (wasSaved) next.delete(jobId);
        else next.add(jobId);
        return next;
      });

      try {
        if (wasSaved) {
          await savedJobsApi.remove(jobId);
        } else {
          await savedJobsApi.save(jobId);
        }
        if (gen !== generationRef.current) {
          return { saved: !wasSaved, ok: false };
        }
        setVersion((v) => v + 1);
        return { saved: !wasSaved, ok: true };
      } catch (err) {
        if (gen !== generationRef.current) {
          return { saved: wasSaved, ok: false };
        }
        // Per-job rollback ONLY: never revert unrelated successful operations (e.g., Job B stays saved if Job A fails).
        commitSavedIds((prev) => {
          const next = new Set(prev);
          if (wasSaved) next.add(jobId);
          else next.delete(jobId);
          return next;
        });
        return {
          saved: wasSaved,
          ok: false,
          error: err instanceof ApiError ? err.message : 'Unable to update saved job.',
        };
      } finally {
        if (gen === generationRef.current) {
          setBusy(jobId, false);
        }
      }
    },
    [isAuthenticated, commitSavedIds, setBusy]
  );

  const removeSaved = useCallback(
    async (jobId: string): Promise<{ ok: boolean; error?: string }> => {
      if (!savedIdsRef.current.has(jobId)) return { ok: true };
      const res = await toggleSave(jobId);
      return { ok: res.ok, error: res.error };
    },
    [toggleSave]
  );

  const isSaved = useCallback((jobId: string) => savedIds.has(jobId), [savedIds]);

  return (
    <SavedJobsContext.Provider
      value={{ savedIds, busyIds, version, isSaved, syncStatusForJobIds, toggleSave, removeSaved, markKnownSaved }}
    >
      {children}
    </SavedJobsContext.Provider>
  );
}

export function useSavedJobs(): SavedJobsContextValue {
  const ctx = useContext(SavedJobsContext);
  if (!ctx) {
    throw new Error('useSavedJobs must be used inside SavedJobsProvider.');
  }
  return ctx;
}
