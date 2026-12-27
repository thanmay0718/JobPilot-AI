import type { ReactNode } from 'react';
import { Button } from '../../components/ui/Button';
import { ProgressBar } from '../../components/ui/Primitives';
import { FlowLayout } from '../auth/FlowLayout';

export const ONBOARDING_STEPS = [
  { id: 'welcome', path: '/onboarding/welcome', label: 'Welcome' },
  { id: 'personal', path: '/onboarding/personal', label: 'Personal' },
  { id: 'education', path: '/onboarding/education', label: 'Education' },
  { id: 'skills', path: '/onboarding/skills', label: 'Skills' },
  { id: 'preferences', path: '/onboarding/preferences', label: 'Preferences' },
  { id: 'resume', path: '/onboarding/resume', label: 'Resume' },
  { id: 'review', path: '/onboarding/review', label: 'Review' },
] as const;

export function OnboardingLayout({
  stepIndex,
  title,
  subtitle,
  direction,
  onSignOut,
  onBack,
  onContinue,
  continueLabel = 'Continue',
  continueLoading = false,
  continueDisabled = false,
  hideFooter = false,
  error,
  children,
}: {
  stepIndex: number;
  title: string;
  subtitle: string;
  direction: 'forward' | 'back';
  onSignOut: () => void;
  onBack?: () => void;
  onContinue?: () => void;
  continueLabel?: string;
  continueLoading?: boolean;
  continueDisabled?: boolean;
  hideFooter?: boolean;
  error?: string | null;
  children: ReactNode;
}) {
  const total = ONBOARDING_STEPS.length;
  const pct = Math.round(((stepIndex + 1) / total) * 100);

  return (
    <FlowLayout
      rightSlot={
        <Button variant="ghost" size="sm" onClick={onSignOut}>
          Sign out
        </Button>
      }
    >
      <div className="jp-onboard">
        <div className="jp-onboard__progress">
          <div className="jp-row-between" style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
            <span>
              Step {stepIndex + 1} of {total} · {ONBOARDING_STEPS[stepIndex]?.label}
            </span>
            <span className="jp-tabular">{pct}%</span>
          </div>
          <ProgressBar value={pct} tone="accent" />
        </div>

        <section
          key={stepIndex}
          className={`jp-onboard__card jp-step-anim--${direction}`}
          aria-labelledby="jp-onboard-heading"
        >
          <h1 id="jp-onboard-heading" className="jp-onboard__title">
            {title}
          </h1>
          <p className="jp-onboard__sub">{subtitle}</p>

          {error ? (
            <div className="jp-inline-error" role="alert" style={{ marginTop: 20 }}>
              {error}
            </div>
          ) : null}

          <div style={{ marginTop: 28 }}>{children}</div>

          {!hideFooter ? (
            <div className="jp-onboard__footer">
              <div>
                {onBack ? (
                  <Button variant="secondary" onClick={onBack} disabled={continueLoading}>
                    Back
                  </Button>
                ) : null}
              </div>
              {onContinue ? (
                <Button
                  variant="primary"
                  size="lg"
                  loading={continueLoading}
                  disabled={continueDisabled}
                  onClick={onContinue}
                >
                  {continueLabel}
                </Button>
              ) : null}
            </div>
          ) : null}
        </section>
      </div>
    </FlowLayout>
  );
}
