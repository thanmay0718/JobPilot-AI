import { useEffect, useState } from 'react';
import { ApiError } from '../../api/client';
import type { ExperienceLevel } from '../../api/models';
import { profileApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { OnboardingLayout } from './OnboardingLayout';

export function PersonalStep({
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
  const { user, refreshOnboardingStatus } = useAuth();
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [fullName, setFullName] = useState(user?.fullName ?? '');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [collegeName, setCollegeName] = useState('');
  const [degree, setDegree] = useState('');
  const [branch, setBranch] = useState('');
  const [graduationYear, setGraduationYear] = useState('');
  const [experienceLevel, setExperienceLevel] = useState<ExperienceLevel>('FRESHER');
  const [currentCity, setCurrentCity] = useState('');
  const [currentState, setCurrentState] = useState('');
  const [currentCountry, setCurrentCountry] = useState('India');
  const [githubUrl, setGithubUrl] = useState('');
  const [linkedinUrl, setLinkedinUrl] = useState('');
  const [portfolioUrl, setPortfolioUrl] = useState('');

  useEffect(() => {
    let active = true;
    profileApi
      .get()
      .then((res) => {
        if (!active || !res?.profile) return;
        const p = res.profile;
        if (p.fullName) setFullName(p.fullName);
        if (p.phoneNumber) setPhoneNumber(p.phoneNumber);
        if (p.collegeName) setCollegeName(p.collegeName);
        if (p.degree) setDegree(p.degree);
        if (p.branch) setBranch(p.branch);
        if (p.graduationYear) setGraduationYear(String(p.graduationYear));
        if (p.experienceLevel) setExperienceLevel(p.experienceLevel);
        if (p.currentCity) setCurrentCity(p.currentCity);
        if (p.currentState) setCurrentState(p.currentState);
        if (p.currentCountry) setCurrentCountry(p.currentCountry);
        if (p.githubUrl) setGithubUrl(p.githubUrl);
        if (p.linkedinUrl) setLinkedinUrl(p.linkedinUrl);
        if (p.portfolioUrl) setPortfolioUrl(p.portfolioUrl);
      })
      .catch(() => {
        // Keep prefilled name from auth user if profile fetch fails transiently.
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const handleSave = async () => {
    setError(null);
    if (!fullName.trim()) {
      setError('Please enter your full name.');
      return;
    }
    if (!phoneNumber.trim()) {
      setError('Phone number is required to complete your profile.');
      return;
    }
    const gradNum = graduationYear.trim() ? Number(graduationYear.trim()) : null;
    if (gradNum !== null && (!Number.isInteger(gradNum) || gradNum < 1990 || gradNum > 2050)) {
      setError('Graduation year must be between 1990 and 2050.');
      return;
    }

    setSaving(true);
    try {
      await profileApi.update({
        fullName: fullName.trim(),
        phoneNumber: phoneNumber.trim() || null,
        collegeName: collegeName.trim() || null,
        degree: degree.trim() || null,
        branch: branch.trim() || null,
        graduationYear: gradNum,
        experienceLevel,
        currentCity: currentCity.trim() || null,
        currentState: currentState.trim() || null,
        currentCountry: currentCountry.trim() || null,
        githubUrl: githubUrl.trim() || null,
        linkedinUrl: linkedinUrl.trim() || null,
        portfolioUrl: portfolioUrl.trim() || null,
      });
      await refreshOnboardingStatus();
      onNext();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to save personal details.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <OnboardingLayout
      stepIndex={1}
      title="Tell us about yourself."
      subtitle="These details personalize eligibility checks and keep your profile accurate."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={handleSave}
      continueLoading={saving}
      continueDisabled={loading}
      error={error}
    >
      <div className="jp-stack" style={{ gap: 16 }}>
        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="p-name" className="jp-field__label">Full name</label>
            <input id="p-name" className="jp-input" value={fullName} onChange={(e) => setFullName(e.target.value)} maxLength={150} />
          </div>
          <div className="jp-field">
            <label htmlFor="p-phone" className="jp-field__label">Phone number *</label>
            <input id="p-phone" className="jp-input" placeholder="+91 98765 43210" value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} required />
          </div>
        </div>

        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="p-college" className="jp-field__label">College / University</label>
            <input id="p-college" className="jp-input" value={collegeName} onChange={(e) => setCollegeName(e.target.value)} />
          </div>
          <div className="jp-field">
            <label htmlFor="p-degree" className="jp-field__label">Degree</label>
            <input id="p-degree" className="jp-input" placeholder="e.g. B.Tech" value={degree} onChange={(e) => setDegree(e.target.value)} />
          </div>
        </div>

        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="p-branch" className="jp-field__label">Specialization / Branch</label>
            <input id="p-branch" className="jp-input" placeholder="e.g. Computer Science" value={branch} onChange={(e) => setBranch(e.target.value)} />
          </div>
          <div className="jp-field">
            <label htmlFor="p-grad" className="jp-field__label">Graduation year</label>
            <input id="p-grad" type="number" min={1990} max={2050} className="jp-input" placeholder="2026" value={graduationYear} onChange={(e) => setGraduationYear(e.target.value)} />
          </div>
        </div>

        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="p-exp" className="jp-field__label">Experience level</label>
            <select id="p-exp" className="jp-select" value={experienceLevel} onChange={(e) => setExperienceLevel(e.target.value as ExperienceLevel)}>
              <option value="INTERN">Intern</option>
              <option value="FRESHER">Fresher (0 years)</option>
              <option value="JUNIOR">Junior (1–2 years)</option>
              <option value="MID_LEVEL">Mid-level (3–5 years)</option>
              <option value="SENIOR">Senior (5+ years)</option>
            </select>
          </div>
          <div className="jp-field">
            <label htmlFor="p-city" className="jp-field__label">Current city</label>
            <input id="p-city" className="jp-input" placeholder="Hyderabad" value={currentCity} onChange={(e) => setCurrentCity(e.target.value)} />
          </div>
        </div>

        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="p-state" className="jp-field__label">State (optional)</label>
            <input id="p-state" className="jp-input" placeholder="Telangana" value={currentState} onChange={(e) => setCurrentState(e.target.value)} />
          </div>
          <div className="jp-field">
            <label htmlFor="p-country" className="jp-field__label">Country</label>
            <input id="p-country" className="jp-input" value={currentCountry} onChange={(e) => setCurrentCountry(e.target.value)} />
          </div>
        </div>

        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="p-gh" className="jp-field__label">GitHub URL (optional)</label>
            <input id="p-gh" className="jp-input" placeholder="https://github.com/…" value={githubUrl} onChange={(e) => setGithubUrl(e.target.value)} />
          </div>
          <div className="jp-field">
            <label htmlFor="p-li" className="jp-field__label">LinkedIn URL (optional)</label>
            <input id="p-li" className="jp-input" placeholder="https://linkedin.com/in/…" value={linkedinUrl} onChange={(e) => setLinkedinUrl(e.target.value)} />
          </div>
        </div>

        <div className="jp-field">
          <label htmlFor="p-pf" className="jp-field__label">Portfolio URL (optional)</label>
          <input id="p-pf" className="jp-input" placeholder="https://…" value={portfolioUrl} onChange={(e) => setPortfolioUrl(e.target.value)} />
        </div>
      </div>
    </OnboardingLayout>
  );
}
