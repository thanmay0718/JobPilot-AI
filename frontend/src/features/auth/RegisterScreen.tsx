import { useState, type FormEvent } from 'react';
import { ApiError } from '../../api/client';
import { authApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { FlowLayout } from './FlowLayout';

export function RegisterScreen({
  onSuccess,
  onGoLogin,
  onGoWelcome,
}: {
  onSuccess: () => void;
  onGoLogin: () => void;
  onGoWelcome: () => void;
}) {
  const { setSessionFromAuth } = useAuth();
  const [firstName, setFirstName] = useState('');
  const [lastName, setLastName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);

    const fn = firstName.trim();
    const ln = lastName.trim();
    const em = email.trim();

    if (!fn || fn.length > 75) {
      setError('First name is required (max 75 characters).');
      return;
    }
    if (!ln || ln.length > 75) {
      setError('Last name is required (max 75 characters).');
      return;
    }
    if (!em || !em.includes('@') || em.length > 255) {
      setError('Please enter a valid email address.');
      return;
    }
    if (password.length < 8 || password.length > 72) {
      setError('Password must be between 8 and 72 characters.');
      return;
    }
    if (password !== confirmPassword) {
      setError('Passwords do not match.');
      return;
    }

    setSubmitting(true);
    try {
      const auth = await authApi.register({ firstName: fn, lastName: ln, email: em, password });
      await setSessionFromAuth(auth);
      onSuccess();
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.status === 409 ? 'An account with this email already exists.' : err.message);
      } else {
        setError('Unable to create your account right now. Please try again.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <FlowLayout
      onBrandClick={onGoWelcome}
      rightSlot={
        <Button variant="ghost" size="sm" onClick={onGoLogin}>
          Sign in
        </Button>
      }
    >
      <div className="jp-auth-card jp-reveal" style={{ maxWidth: 480 }}>
        <h1 className="jp-auth-card__title">Create your account.</h1>
        <p className="jp-auth-card__sub">Let's personalize your job search.</p>

        <form onSubmit={handleSubmit} className="jp-stack" style={{ marginTop: 28, gap: 16 }} noValidate>
          {error ? (
            <div className="jp-inline-error" role="alert">
              {error}
            </div>
          ) : null}

          <div className="jp-form-grid-2">
            <div className="jp-field">
              <label htmlFor="reg-first" className="jp-field__label">First name</label>
              <input
                id="reg-first"
                type="text"
                autoComplete="given-name"
                maxLength={75}
                className="jp-input"
                value={firstName}
                onChange={(e) => setFirstName(e.target.value)}
                disabled={submitting}
                required
              />
            </div>
            <div className="jp-field">
              <label htmlFor="reg-last" className="jp-field__label">Last name</label>
              <input
                id="reg-last"
                type="text"
                autoComplete="family-name"
                maxLength={75}
                className="jp-input"
                value={lastName}
                onChange={(e) => setLastName(e.target.value)}
                disabled={submitting}
                required
              />
            </div>
          </div>

          <div className="jp-field">
            <label htmlFor="reg-email" className="jp-field__label">Email address</label>
            <input
              id="reg-email"
              type="email"
              autoComplete="email"
              maxLength={255}
              className="jp-input"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              disabled={submitting}
              required
            />
          </div>

          <div className="jp-field">
            <label htmlFor="reg-password" className="jp-field__label">Password</label>
            <div className="jp-pw-wrap">
              <input
                id="reg-password"
                type={showPassword ? 'text' : 'password'}
                autoComplete="new-password"
                className="jp-input"
                style={{ paddingRight: 64 }}
                placeholder="8 to 72 characters"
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

          <div className="jp-field">
            <label htmlFor="reg-confirm" className="jp-field__label">Confirm password</label>
            <input
              id="reg-confirm"
              type={showPassword ? 'text' : 'password'}
              autoComplete="new-password"
              className="jp-input"
              placeholder="Re-enter your password"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              disabled={submitting}
              required
            />
          </div>

          <Button type="submit" variant="primary" size="lg" loading={submitting} style={{ marginTop: 8, width: '100%' }}>
            Create account
          </Button>
        </form>

        <p style={{ marginTop: 24, textAlign: 'center', fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
          Already have an account?{' '}
          <button
            type="button"
            onClick={onGoLogin}
            style={{ background: 'transparent', border: 0, color: 'var(--accent-primary)', fontWeight: 500, cursor: 'pointer', padding: 0 }}
          >
            Sign in
          </button>
        </p>
      </div>
    </FlowLayout>
  );
}
