import { useEffect, useState } from 'react';
import { ApiError } from '../../api/client';
import type { RemotePreference, RoleCategory } from '../../api/models';
import { preferencesApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { SegmentedControl } from '../../components/ui/Primitives';
import { OnboardingLayout } from './OnboardingLayout';

const ROLE_OPTIONS: { id: RoleCategory; label: string }[] = [
  { id: 'SDE_SOFTWARE_ENGINEER', label: 'Software Engineer (SDE)' },
  { id: 'JAVA_BACKEND_DEVELOPER', label: 'Java Backend Developer' },
  { id: 'FULL_STACK_DEVELOPER', label: 'Full Stack Developer' },
  { id: 'SOFTWARE_ENGINEERING_INTERN', label: 'Software Engineering Intern' },
  { id: 'GRADUATE_ENGINEER_TRAINEE', label: 'Graduate Engineer Trainee' },
];

const LOCATION_SUGGESTIONS = ['Hyderabad', 'Bengaluru', 'Chennai', 'Pune', 'Mumbai', 'Gurugram', 'Remote'];

export function PreferencesStep({
  direction,
  onBack,
  onNext,
  onSignOut,
}: {
  direction: 'forward' | 'back';
  onBack: () => void;
  onNext: () => void;
  onSignOut: () => void;
}) {
  const { refreshOnboardingStatus } = useAuth();
  const [roles, setRoles] = useState<RoleCategory[]>([]);
  const [locations, setLocations] = useState<string[]>([]);
  const [remotePreference, setRemotePreference] = useState<RemotePreference>('ANY');
  const [minMatchScore, setMinMatchScore] = useState('70');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    preferencesApi
      .get()
      .then((res) => {
        if (!res) return;
        if (res.remotePreference) setRemotePreference(res.remotePreference);
        if (res.minMatchScore != null) setMinMatchScore(String(res.minMatchScore));
        if (Array.isArray(res.preferredRoles)) {
          setRoles(res.preferredRoles.map((r) => r.roleCategory));
        }
        if (Array.isArray(res.preferredLocations)) {
          setLocations(res.preferredLocations.map((l) => l.city));
        }
      })
      .catch(() => {
        // Fresh candidate may have default/empty preferences.
      });
  }, []);

  const toggleRole = (role: RoleCategory) => {
    setRoles((prev) => (prev.includes(role) ? prev.filter((r) => r !== role) : [...prev, role]));
  };

  const toggleLocation = (city: string) => {
    setLocations((prev) => (prev.includes(city) ? prev.filter((c) => c !== city) : [...prev, city]));
  };

  const handleSave = async () => {
    setError(null);
    const score = Number(minMatchScore);
    if (!Number.isFinite(score) || score < 0 || score > 100) {
      setError('Minimum match score must be between 0 and 100.');
      return;
    }
    setSaving(true);
    try {
      await preferencesApi.update({
        remotePreference,
        salaryCurrency: 'INR',
        minMatchScore: Math.round(score),
        preferredRoles: roles.map((roleCategory, idx) => ({ roleCategory, priorityRank: idx + 1 })),
        preferredLocations: locations.map((city) => ({
          city,
          countryCode: 'IN',
          remoteRegion: city.toLowerCase() === 'remote',
        })),
      });
      await refreshOnboardingStatus();
      onNext();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to save job preferences.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <OnboardingLayout
      stepIndex={4}
      title="What opportunity are you looking for?"
      subtitle="Select the roles, work arrangement, and locations you want JobPilot to prioritize."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={handleSave}
      continueLoading={saving}
      error={error}
    >
      <div className="jp-stack" style={{ gap: 24 }}>
        <div>
          <p className="jp-field__label" style={{ marginBottom: 10 }}>Target roles</p>
          <div className="jp-stack" style={{ gap: 8 }}>
            {ROLE_OPTIONS.map((opt) => {
              const selected = roles.includes(opt.id);
              return (
                <button
                  key={opt.id}
                  type="button"
                  className="jp-pick-card"
                  data-selected={selected}
                  onClick={() => toggleRole(opt.id)}
                >
                  <span style={{ fontSize: 'var(--text-support)', fontWeight: 500 }}>{opt.label}</span>
                  <span style={{ fontSize: 'var(--text-label)', color: selected ? '#7cc0ff' : 'var(--text-muted)' }}>
                    {selected ? 'Selected' : 'Select'}
                  </span>
                </button>
              );
            })}
          </div>
        </div>

        <div>
          <p className="jp-field__label" style={{ marginBottom: 10 }}>Work mode preference</p>
          <SegmentedControl
            label="Work mode preference"
            value={remotePreference}
            onChange={setRemotePreference}
            options={[
              { value: 'ANY', label: 'Any' },
              { value: 'REMOTE_ONLY', label: 'Remote' },
              { value: 'HYBRID', label: 'Hybrid' },
              { value: 'ONSITE_ONLY', label: 'Onsite' },
            ]}
          />
        </div>

        <div>
          <p className="jp-field__label" style={{ marginBottom: 10 }}>Preferred locations</p>
          <div className="jp-row" style={{ gap: 8 }}>
            {LOCATION_SUGGESTIONS.map((city) => {
              const selected = locations.includes(city);
              return (
                <button
                  key={city}
                  type="button"
                  className="jp-chip"
                  data-selected={selected}
                  onClick={() => toggleLocation(city)}
                >
                  {selected ? '✓ ' : '+ '}
                  {city}
                </button>
              );
            })}
          </div>
        </div>

        <div className="jp-field" style={{ maxWidth: 220 }}>
          <label htmlFor="pref-score" className="jp-field__label">Minimum match score (%)</label>
          <input
            id="pref-score"
            type="number"
            min={0}
            max={100}
            className="jp-input jp-tabular"
            value={minMatchScore}
            onChange={(e) => setMinMatchScore(e.target.value)}
          />
        </div>
      </div>
    </OnboardingLayout>
  );
}
