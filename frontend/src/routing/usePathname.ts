import { useCallback, useEffect, useState } from 'react';

export function usePathname() {
  const [pathname, setPathname] = useState<string>(() => window.location.pathname || '/');
  const [direction, setDirection] = useState<'forward' | 'back'>('forward');

  useEffect(() => {
    const onPop = () => {
      setDirection('back');
      setPathname(window.location.pathname || '/');
    };
    window.addEventListener('popstate', onPop);
    return () => window.removeEventListener('popstate', onPop);
  }, []);

  const navigate = useCallback((to: string, opts?: { replace?: boolean; direction?: 'forward' | 'back' }) => {
    const nextDir = opts?.direction ?? 'forward';
    setDirection(nextDir);
    if (window.location.pathname !== to) {
      if (opts?.replace) {
        window.history.replaceState({}, '', to);
      } else {
        window.history.pushState({}, '', to);
      }
    }
    setPathname(to);
    window.scrollTo({ top: 0, behavior: 'auto' });
  }, []);

  return { pathname, direction, navigate };
}

export function getFirstName(fullName?: string | null): string {
  if (!fullName) return 'there';
  const trimmed = fullName.trim();
  if (!trimmed) return 'there';
  return trimmed.split(/\s+/)[0] ?? 'there';
}

export function getInitials(fullName?: string | null): string {
  if (!fullName) return 'JP';
  const parts = fullName.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return 'JP';
  if (parts.length === 1) return parts[0]!.slice(0, 2).toUpperCase();
  return `${parts[0]![0] ?? ''}${parts[parts.length - 1]![0] ?? ''}`.toUpperCase();
}
