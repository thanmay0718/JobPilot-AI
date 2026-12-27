import { useEffect, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import { authApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { FlowLayout } from './FlowLayout';

function extractTokenFromHash(): string | null {
  if (typeof window === 'undefined') return null;
  const hash = window.location.hash || '';
  const match = hash.match(/(?:^#|&)token=([^&]+)/);
  if (!match?.[1]) return null;
  try {
    const decoded = decodeURIComponent(match[1]).trim();
    return decoded.length > 0 ? decoded : null;
  } catch {
    return null;
  }
}

/**
 * Explicit email verification confirmation screen (StrictMode-safe).
 * Captures the single-use token synchronously in component memory BEFORE any
 * effect strips the URL fragment, so React StrictMode's double-effect cycle
 * never loses the token. Never stores raw tokens in browser storage or logs.
 */
export function VerifyEmailScreen({
  onGoHome,
}: {
  onGoHome: () => void;
}) {
  const { isAuthenticated, refreshUser } = useAuth();
  const [token] = useState<string | null>(() => extractTokenFromHash());
  const [status, setStatus] = useState<'ready' | 'missing' | 'verifying' | 'success' | 'error'>(() =>
    token ? 'ready' : 'missing'
  );
  const [message, setMessage] = useState<string>(() =>
    token
      ? ''
      : 'No verification token was found in this link. Please request a fresh verification email from your dashboard.'
  );
  const submittingRef = useRef(false);

  useEffect(() => {
    // Strip the fragment from the address bar/history once the token is safely held in memory.
    if (window.location.hash) {
      window.history.replaceState({}, '', window.location.pathname + window.location.search);
    }
  }, []);

  const handleConfirm = async () => {
    if (!token || submittingRef.current) return;
    submittingRef.current = true;
    setStatus('verifying');
    setMessage('');
    try {
      const res = await authApi.confirmEmailVerification(token);
      if (isAuthenticated) {
        await refreshUser();
      }
      setStatus('success');
      setMessage(res.message || 'Your email address has been verified.');
    } catch (err) {
      setStatus('error');
      setMessage(
        err instanceof ApiError
          ? err.message
          : 'Unable to verify this link. It may have expired or already been used.'
      );
    } finally {
      submittingRef.current = false;
    }
  };

  return (
    <FlowLayout onBrandClick={onGoHome}>
      <div className="jp-auth-card jp-reveal" style={{ textAlign: 'center' }}>
        {status === 'success' ? (
          <div style={{ marginBottom: 20 }}>
            <div className="jp-check-orb" style={{ width: 64, height: 64 }} aria-hidden="true">
              <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round">
                <path d="M5 13l4 4L19 7" />
              </svg>
            </div>
          </div>
        ) : null}

        <h1 className="jp-auth-card__title">
          {status === 'success' ? 'Email verified.' : 'Verify your email.'}
        </h1>
        <p className="jp-auth-card__sub" style={{ marginTop: 10 }}>
          {status === 'ready'
            ? 'Click the button below to confirm your email address securely.'
            : status === 'verifying'
              ? 'Confirming your email address…'
              : message}
        </p>

        <div className="jp-stack" style={{ marginTop: 28, gap: 12 }}>
          {status === 'ready' || status === 'verifying' ? (
            <Button
              variant="primary"
              size="lg"
              loading={status === 'verifying'}
              disabled={status === 'verifying'}
              onClick={handleConfirm}
              style={{ width: '100%' }}
            >
              Confirm email address
            </Button>
          ) : null}

          <Button
            variant={status === 'success' ? 'primary' : 'secondary'}
            size="lg"
            onClick={onGoHome}
            style={{ width: '100%' }}
          >
            {isAuthenticated ? 'Return to dashboard' : 'Go to sign in'}
          </Button>
        </div>
      </div>
    </FlowLayout>
  );
}
