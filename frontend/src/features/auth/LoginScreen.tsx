import { useState, type FormEvent } from 'react';
import { ApiError } from '../../api/client';
import type { OnboardingStatusResponse } from '../../api/models';
import { authApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { FlowLayout } from './FlowLayout';

export function LoginScreen({
  onSuccess,
  onGoRegister,
  onGoWelcome,
}: {
  onSuccess: (status: OnboardingStatusResponse | null) => void;
  onGoRegister: () => void;
  onGoWelcome: () => void;
}) {
  const { setSessionFromAuth } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !trimmedEmail.includes('@')) {
      setError('Please enter a valid email address.');
      return;
    }
    if (!password) {
      setError('Please enter your password.');
      return;
    }

    setSubmitting(true);
    try {
      const auth = await authApi.login({ email: trimmedEmail, password });
      const status = await setSessionFromAuth(auth);
      onSuccess(status);
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.status === 401) {
          setError('Invalid email or password. Please try again.');
        } else {
          setError(err.message);
        }
      } else {
        setError('Unable to sign in right now. Please try again.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <FlowLayout
      onBrandClick={onGoWelcome}
      rightSlot={
        <Button variant="ghost" size="sm" onClick={onGoRegister}>
          Create account
        </Button>
      }
    >
      <div className="jp-auth-card jp-reveal">
        <h1 className="jp-auth-card__title">Welcome back.</h1>
        <p className="jp-auth-card__sub">Sign in to continue your job search.</p>

        <form onSubmit={handleSubmit} className="jp-stack" style={{ marginTop: 28, gap: 16 }} noValidate>
          {error ? (
            <div className="jp-inline-error" role="alert">
              {error}
            </div>
          ) : null}

          <div className="jp-field">
            <label htmlFor="login-email" className="jp-field__label">
              Email address
            </label>
            <input
              id="login-email"
              type="email"
              autoComplete="email"
              className="jp-input"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              disabled={submitting}
              required
            />
          </div>

          <div className="jp-field">
            <label htmlFor="login-password" className="jp-field__label">
              Password
            </label>
            <div className="jp-pw-wrap">
              <input
                id="login-password"
                type={showPassword ? 'text' : 'password'}
                autoComplete="current-password"
                className="jp-input"
                style={{ paddingRight: 64 }}
                placeholder="Enter your password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                disabled={submitting}
                required
              />
              <button
                type="button"
                className="jp-pw-toggle"
                onClick={() => setShowPassword((v) => !v)}
                aria-label={showPassword ? 'Hide password' : 'Show password'}
              >
                {showPassword ? 'Hide' : 'Show'}
              </button>
            </div>
          </div>

          <Button type="submit" variant="primary" size="lg" loading={submitting} style={{ marginTop: 8, width: '100%' }}>
            Sign in
          </Button>
        </form>

        <p style={{ marginTop: 24, textAlign: 'center', fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
          New to JobPilot AI?{' '}
          <button
            type="button"
            onClick={onGoRegister}
            style={{ background: 'transparent', border: 0, color: 'var(--accent-primary)', fontWeight: 500, cursor: 'pointer', padding: 0 }}
          >
            Create an account
          </button>
        </p>
      </div>
    </FlowLayout>
  );
}
