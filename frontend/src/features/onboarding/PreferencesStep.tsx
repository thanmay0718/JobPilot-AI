import { useCallback, useEffect, useMemo, useState } from 'react';
import { ApiError } from '../../api/client';
import type {
  JobPreferencesResponse,
  PreferredLocationDto,
  PreferredRoleDto,
  RemotePreference,
  RoleCategory,
} from '../../api/models';
import { preferencesApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { CloseIcon } from '../../components/ui/Icons';
import { MatchScoreSlider } from '../../components/ui/MatchScoreSlider';
import { SegmentedControl } from '../../components/ui/Primitives';
import { LOCATION_CATALOG, ROLE_CATALOG, formatLocationLabel } from '../../data/catalogs';
import { OnboardingLayout } from './OnboardingLayout';

function roleKey(r: PreferredRoleDto): string {
  return r.roleCategory ? `CAT:${r.roleCategory}` : `CUSTOM:${(r.customRoleLabel ?? '').toLowerCase()}`;
}

function roleDisplayLabel(r: PreferredRoleDto): string {
  if (r.customRoleLabel) return r.customRoleLabel;
  const match = ROLE_CATALOG.find((c) => c.roleCategory === r.roleCategory);
  return match ? match.label : String(r.roleCategory ?? '').replace(/_/g, ' ');
}

function locKey(l: PreferredLocationDto): string {
  const norm = l.city.trim().toLowerCase();
  const alias =
    norm === 'bangalore' ? 'bengaluru' :
    norm === 'gurgaon' ? 'gurugram' :
    norm === 'vizag' ? 'visakhapatnam' : norm;
  return `${alias}|${(l.countryCode || 'IN').toUpperCase()}`;
}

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
  const [loadedPref, setLoadedPref] = useState<JobPreferencesResponse | null>(null);
  const [loadFailed, setLoadFailed] = useState(false);
  const [loading, setLoading] = useState(true);
  const [roles, setRoles] = useState<PreferredRoleDto[]>([]);
  const [locations, setLocations] = useState<PreferredLocationDto[]>([]);
  const [remotePreference, setRemotePreference] = useState<RemotePreference>('ANY');
  const [minMatchScore, setMinMatchScore] = useState<number>(70);
  const [roleQuery, setRoleQuery] = useState('');
  const [locQuery, setLocQuery] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadPreferences = useCallback(async () => {
    setLoading(true);
    setLoadFailed(false);
    setError(null);
    try {
      const res = await preferencesApi.get();
      setLoadedPref(res);
      setRemotePreference(res.remotePreference ?? 'ANY');
      setMinMatchScore(res.minMatchScore != null ? Number(res.minMatchScore) : 70);
      setRoles(Array.isArray(res.preferredRoles) ? res.preferredRoles : []);
      setLocations(Array.isArray(res.preferredLocations) ? res.preferredLocations : []);
    } catch (err) {
      setLoadFailed(true);
      setError(err instanceof ApiError ? err.message : 'Unable to load saved preferences. Retry before saving.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadPreferences();
  }, [loadPreferences]);

  const roleMatches = useMemo(() => {
    const q = roleQuery.trim().toLowerCase();
    if (!q) return ROLE_CATALOG.slice(0, 8);
    return ROLE_CATALOG.filter(
      (opt) =>
        opt.label.toLowerCase().includes(q) ||
        opt.aliases.some((a) => a.toLowerCase().includes(q))
    ).slice(0, 8);
  }, [roleQuery]);

  const locationMatches = useMemo(() => {
    const q = locQuery.trim().toLowerCase();
    if (!q) return LOCATION_CATALOG.slice(0, 8);
    return LOCATION_CATALOG.filter(
      (opt) =>
        opt.city.toLowerCase().includes(q) ||
        (opt.state ?? '').toLowerCase().includes(q) ||
        opt.aliases.some((a) => a.toLowerCase().includes(q))
    ).slice(0, 8);
  }, [locQuery]);

  const addRole = (roleCategory?: RoleCategory, customLabel?: string) => {
    const candidate: PreferredRoleDto = roleCategory
      ? { roleCategory, customRoleLabel: customLabel ?? null, priorityRank: roles.length + 1 }
      : { roleCategory: null, customRoleLabel: (customLabel ?? '').trim(), priorityRank: roles.length + 1 };
    if (!candidate.roleCategory && !candidate.customRoleLabel) return;
    if (roles.some((r) => roleKey(r) === roleKey(candidate))) {
      setRoleQuery('');
      return;
    }
    setRoles((prev) => [...prev, { ...candidate, priorityRank: prev.length + 1 }]);
    setRoleQuery('');
  };

  const addLocation = (loc: PreferredLocationDto) => {
    if (locations.some((l) => locKey(l) === locKey(loc))) {
      setLocQuery('');
      return;
    }
    setLocations((prev) => [...prev, loc]);
    setLocQuery('');
  };

  const handleSave = async () => {
    if (loadFailed) {
      setError('Cannot overwrite preferences because existing values failed to load. Please retry loading first.');
      return;
    }
    setError(null);
    const safeScore = Math.max(0, Math.min(100, Math.round(minMatchScore)));
    setSaving(true);
    try {
      await preferencesApi.update({
        remotePreference,
        minExpectedSalary: loadedPref?.minExpectedSalary ?? null,
        maxExpectedSalary: loadedPref?.maxExpectedSalary ?? null,
        salaryCurrency: loadedPref?.salaryCurrency || 'INR',
        noticePeriodDays: loadedPref?.noticePeriodDays ?? null,
        minMatchScore: safeScore,
        preferredRoles: roles.map((r, idx) => ({ ...r, priorityRank: idx + 1 })),
        preferredLocations: locations,
      });
      await refreshOnboardingStatus();
      onNext();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to save job preferences.');
    } finally {
      setSaving(false);
    }
  };

  const exactRoleExists = roleMatches.some((m) => m.label.toLowerCase() === roleQuery.trim().toLowerCase());
  const exactLocExists = locationMatches.some((m) => m.city.toLowerCase() === locQuery.trim().toLowerCase());

  return (
    <OnboardingLayout
      stepIndex={4}
      title="What opportunity are you looking for?"
      subtitle="Search roles, cities, or add your own custom preferences."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={handleSave}
      continueLoading={saving}
      continueDisabled={loading || loadFailed}
      error={error}
    >
      {loadFailed ? (
        <Button variant="secondary" size="sm" onClick={loadPreferences}>
          Retry loading preferences
        </Button>
      ) : (
        <div className="jp-stack" style={{ gap: 26 }}>
          {/* Dynamic Searchable Job Roles */}
          <div className="jp-field">
            <label htmlFor="role-search" className="jp-field__label">Preferred job roles</label>
            <input
              id="role-search"
              className="jp-input"
              placeholder="Search job roles, technologies or designations"
              value={roleQuery}
              onChange={(e) => setRoleQuery(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && roleQuery.trim()) {
                  e.preventDefault();
                  const first = roleMatches[0];
                  if (first) addRole(first.roleCategory, first.roleCategory ? undefined : first.label);
                  else addRole(undefined, roleQuery.trim());
                }
              }}
            />
            <div className="jp-row" style={{ marginTop: 8, gap: 6 }}>
              {roleMatches.map((opt) => (
                <button
                  key={opt.label}
                  type="button"
                  className="jp-chip"
                  data-selected={roles.some((r) =>
                    opt.roleCategory ? r.roleCategory === opt.roleCategory : r.customRoleLabel?.toLowerCase() === opt.label.toLowerCase()
                  )}
                  onClick={() => addRole(opt.roleCategory, opt.roleCategory ? undefined : opt.label)}
                >
                  + {opt.label}
                </button>
              ))}
              {roleQuery.trim() && !exactRoleExists ? (
                <button
                  type="button"
                  className="jp-chip"
                  data-selected="true"
                  onClick={() => addRole(undefined, roleQuery.trim())}
                >
                  + Add &ldquo;{roleQuery.trim()}&rdquo;
                </button>
              ) : null}
            </div>
            {roles.length > 0 ? (
              <div className="jp-row" style={{ marginTop: 10, gap: 6 }}>
                {roles.map((r, idx) => (
                  <span key={roleKey(r)} className="jp-chip" data-selected="true" style={{ cursor: 'default' }}>
                    <span>{idx + 1}. {roleDisplayLabel(r)}</span>
                    <button
                      type="button"
                      aria-label={`Remove ${roleDisplayLabel(r)}`}
                      onClick={() => setRoles((prev) => prev.filter((item) => roleKey(item) !== roleKey(r)))}
                      style={{ background: 'transparent', border: 0, color: 'inherit', padding: 0, display: 'inline-flex', cursor: 'pointer' }}
                    >
                      <CloseIcon size={12} />
                    </button>
                  </span>
                ))}
              </div>
            ) : null}
          </div>

          {/* Work mode */}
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

          {/* Dynamic Searchable Locations */}
          <div className="jp-field">
            <label htmlFor="loc-search" className="jp-field__label">Preferred work locations</label>
            <input
              id="loc-search"
              className="jp-input"
              placeholder="Search cities, states or remote locations"
              value={locQuery}
              onChange={(e) => setLocQuery(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && locQuery.trim()) {
                  e.preventDefault();
                  const first = locationMatches[0];
                  if (first) addLocation({ city: first.city, state: first.state, countryCode: first.countryCode, remoteRegion: first.remoteRegion });
                  else addLocation({ city: locQuery.trim(), state: null, countryCode: 'IN', remoteRegion: locQuery.toLowerCase().includes('remote') });
                }
              }}
            />
            <div className="jp-row" style={{ marginTop: 8, gap: 6 }}>
              {locationMatches.map((opt) => (
                <button
                  key={`${opt.city}-${opt.countryCode}`}
                  type="button"
                  className="jp-chip"
                  data-selected={locations.some((l) => locKey(l) === locKey(opt))}
                  onClick={() => addLocation({ city: opt.city, state: opt.state, countryCode: opt.countryCode, remoteRegion: opt.remoteRegion })}
                >
                  + {formatLocationLabel(opt)}
                </button>
              ))}
              {locQuery.trim() && !exactLocExists ? (
                <button
                  type="button"
                  className="jp-chip"
                  data-selected="true"
                  onClick={() => addLocation({ city: locQuery.trim(), state: null, countryCode: 'IN', remoteRegion: locQuery.toLowerCase().includes('remote') })}
                >
                  + Add &ldquo;{locQuery.trim()}&rdquo;
                </button>
              ) : null}
            </div>
            {locations.length > 0 ? (
              <div className="jp-row" style={{ marginTop: 10, gap: 6 }}>
                {locations.map((l) => (
                  <span key={locKey(l)} className="jp-chip" data-selected="true" style={{ cursor: 'default' }}>
                    <span>{formatLocationLabel(l)}</span>
                    <button
                      type="button"
                      aria-label={`Remove ${l.city}`}
                      onClick={() => setLocations((prev) => prev.filter((item) => locKey(item) !== locKey(l)))}
                      style={{ background: 'transparent', border: 0, color: 'inherit', padding: 0, display: 'inline-flex', cursor: 'pointer' }}
                    >
                      <CloseIcon size={12} />
                    </button>
                  </span>
                ))}
              </div>
            ) : null}
          </div>

          {/* Fixed Accessible Minimum Match Score Slider */}
          <MatchScoreSlider value={minMatchScore} onChange={setMinMatchScore} />
        </div>
      )}
    </OnboardingLayout>
  );
}
