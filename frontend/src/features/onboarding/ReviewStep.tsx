import { useEffect, useState } from 'react';
import { ApiError } from '../../api/client';
import type { FullProfileResponse, OnboardingStatusResponse } from '../../api/models';
import { onboardingApi, profileApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { Badge, ProgressBar } from '../../components/ui/Primitives';
import { OnboardingLayout } from './OnboardingLayout';

export function ReviewStep({
  direction,
  onBack,
  onEditStep,
  onComplete,
  onSignOut,
}: {
  direction: 'forward' | 'back';
  onBack: () => void;
  onEditStep: (path: string) => void;
  onComplete: () => void;
  onSignOut: () => void;
}) {
  const { setOnboardingStatus } = useAuth();
  const [data, setData] = useState<FullProfileResponse | null>(null);
  const [status, setStatus] = useState<OnboardingStatusResponse | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    Promise.all([profileApi.get(), onboardingApi.status()])
      .then(([p, s]) => {
        setData(p);
        setStatus(s);
        setOnboardingStatus(s);
      })
      .catch((err) => {
        setError(err instanceof ApiError ? err.message : 'Unable to load profile review.');
      });
  }, [setOnboardingStatus]);

  const handleComplete = async () => {
    setError(null);
    setSubmitting(true);
    try {
      const done = await onboardingApi.complete();
      setOnboardingStatus(done);
      onComplete();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Please complete the required profile fields before finishing.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <OnboardingLayout
      stepIndex={6}
      title="Everything looks good?"
      subtitle="Review your saved information before completing setup."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={handleComplete}
      continueLabel="Complete setup"
      continueLoading={submitting}
      error={error}
    >
      <div className="jp-stack" style={{ gap: 16 }}>
        {status ? (
          <div>
            <div className="jp-row-between" style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)', marginBottom: 6 }}>
              <span>Profile completeness (server-verified)</span>
              <span className="jp-tabular">{status.profileCompletionPercentage}%</span>
            </div>
            <ProgressBar value={status.profileCompletionPercentage} tone="positive" />
            {status.missingRequiredFields.length > 0 ? (
              <div className="jp-row" style={{ marginTop: 10, gap: 6 }}>
                {status.missingRequiredFields.map((f) => (
                  <Badge key={f} tone="warning">Missing: {f}</Badge>
                ))}
              </div>
            ) : null}
          </div>
        ) : null}

        <div className="jp-card" style={{ padding: '14px 16px' }}>
          <div className="jp-row-between">
            <div>
              <strong style={{ fontSize: 'var(--text-support)' }}>Personal details</strong>
              <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                {data?.profile?.fullName || 'Not provided'}
                {data?.profile?.currentCity ? ` · ${data.profile.currentCity}` : ''}
                {data?.profile?.graduationYear ? ` · Class of ${data.profile.graduationYear}` : ''}
              </p>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onEditStep('/onboarding/personal')}>Edit</Button>
          </div>
        </div>

        <div className="jp-card" style={{ padding: '14px 16px' }}>
          <div className="jp-row-between">
            <div>
              <strong style={{ fontSize: 'var(--text-support)' }}>Education</strong>
              <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                {data?.educations?.length ?? 0} saved record(s)
              </p>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onEditStep('/onboarding/education')}>Edit</Button>
          </div>
        </div>

        <div className="jp-card" style={{ padding: '14px 16px' }}>
          <div className="jp-row-between">
            <div>
              <strong style={{ fontSize: 'var(--text-support)' }}>Skills</strong>
              <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                {data?.skills?.length ?? 0} saved skill(s)
              </p>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onEditStep('/onboarding/skills')}>Edit</Button>
          </div>
        </div>

        <div className="jp-card" style={{ padding: '14px 16px' }}>
          <div className="jp-row-between">
            <div>
              <strong style={{ fontSize: 'var(--text-support)' }}>Job preferences</strong>
              <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                {data?.preferences?.preferredRoles?.length ?? 0} role(s) · {data?.preferences?.preferredLocations?.length ?? 0} location(s)
              </p>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onEditStep('/onboarding/preferences')}>Edit</Button>
          </div>
        </div>

        <div className="jp-card" style={{ padding: '14px 16px' }}>
          <div className="jp-row-between">
            <div>
              <strong style={{ fontSize: 'var(--text-support)' }}>Resume</strong>
              <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                {data?.resumes?.[0]
                  ? `${data.resumes[0].fileName} (${data.resumes[0].parseStatus})`
                  : 'No resume uploaded yet'}
              </p>
            </div>
            <Button variant="ghost" size="sm" onClick={() => onEditStep('/onboarding/resume')}>Edit</Button>
          </div>
        </div>
      </div>
    </OnboardingLayout>
  );
}
