import { useEffect, useState } from 'react';
import { ApiError } from '../../api/client';
import type { SkillProficiencyLevel, UserSkillResponse } from '../../api/models';
import { skillsApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { CloseIcon } from '../../components/ui/Icons';
import { OnboardingLayout } from './OnboardingLayout';

const SUGGESTED_SKILLS = [
  'Java', 'Python', 'C++', 'JavaScript', 'TypeScript',
  'Spring Boot', 'React', 'SQL', 'PostgreSQL', 'AWS',
  'Docker', 'Kubernetes', 'Git', 'REST APIs',
];

export function SkillsStep({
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
  const [skills, setSkills] = useState<UserSkillResponse[]>([]);
  const [customSkill, setCustomSkill] = useState('');
  const [proficiency, setProficiency] = useState<SkillProficiencyLevel>('INTERMEDIATE');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = async () => {
    try {
      const list = await skillsApi.list();
      setSkills(Array.isArray(list) ? list : []);
    } catch {
      // ignore initial error
    }
  };

  useEffect(() => {
    load();
  }, []);

  const hasSkill = (name: string) =>
    skills.some((s) => s.skillName.toLowerCase() === name.trim().toLowerCase());

  const addSkill = async (name: string) => {
    const clean = name.trim();
    if (!clean) return;
    if (hasSkill(clean)) {
      setError(`${clean} is already added.`);
      return;
    }
    setError(null);
    setBusy(true);
    try {
      await skillsApi.add({
        skillName: clean,
        category: 'TECHNICAL',
        proficiencyLevel: proficiency,
        primary: skills.length < 5,
      });
      setCustomSkill('');
      await load();
      await refreshOnboardingStatus();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to add skill.');
    } finally {
      setBusy(false);
    }
  };

  const removeSkill = async (id: string) => {
    setError(null);
    try {
      await skillsApi.remove(id);
      await load();
      await refreshOnboardingStatus();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to remove skill.');
    }
  };

  return (
    <OnboardingLayout
      stepIndex={3}
      title="What are you good at?"
      subtitle="Select suggestions or add your own skills. These are never assigned automatically."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={onNext}
      error={error}
    >
      <div className="jp-stack" style={{ gap: 20 }}>
        <div className="jp-form-grid-2">
          <div className="jp-field">
            <label htmlFor="sk-input" className="jp-field__label">Add a skill</label>
            <input
              id="sk-input"
              className="jp-input"
              placeholder="e.g. Microservices"
              value={customSkill}
              onChange={(e) => setCustomSkill(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  addSkill(customSkill);
                }
              }}
            />
          </div>
          <div className="jp-field">
            <label htmlFor="sk-prof" className="jp-field__label">Proficiency</label>
            <select
              id="sk-prof"
              className="jp-select"
              value={proficiency}
              onChange={(e) => setProficiency(e.target.value as SkillProficiencyLevel)}
            >
              <option value="BEGINNER">Beginner</option>
              <option value="INTERMEDIATE">Intermediate</option>
              <option value="ADVANCED">Advanced</option>
              <option value="EXPERT">Expert</option>
            </select>
          </div>
        </div>

        <div>
          <Button variant="secondary" size="sm" loading={busy} disabled={!customSkill.trim()} onClick={() => addSkill(customSkill)}>
            Add skill
          </Button>
        </div>

        <div>
          <p className="jp-field__label" style={{ marginBottom: 10 }}>Suggestions</p>
          <div className="jp-row" style={{ gap: 8 }}>
            {SUGGESTED_SKILLS.map((name) => {
              const selected = hasSkill(name);
              return (
                <button
                  key={name}
                  type="button"
                  className="jp-chip"
                  data-selected={selected}
                  disabled={busy}
                  onClick={() => {
                    if (selected) {
                      const found = skills.find((s) => s.skillName.toLowerCase() === name.toLowerCase());
                      if (found) removeSkill(found.id);
                    } else {
                      addSkill(name);
                    }
                  }}
                >
                  {selected ? '✓ ' : '+ '}
                  {name}
                </button>
              );
            })}
          </div>
        </div>

        <div>
          <p className="jp-field__label" style={{ marginBottom: 10 }}>Your saved skills ({skills.length})</p>
          {skills.length === 0 ? (
            <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-muted)' }}>No skills added yet.</p>
          ) : (
            <div className="jp-row" style={{ gap: 8 }}>
              {skills.map((s) => (
                <span key={s.id} className="jp-chip" data-selected="true" style={{ cursor: 'default' }}>
                  <span>{s.skillName}</span>
                  <button
                    type="button"
                    aria-label={`Remove ${s.skillName}`}
                    onClick={() => removeSkill(s.id)}
                    style={{ background: 'transparent', border: 0, color: 'inherit', padding: 0, display: 'inline-flex', cursor: 'pointer' }}
                  >
                    <CloseIcon size={12} />
                  </button>
                </span>
              ))}
            </div>
          )}
        </div>
      </div>
    </OnboardingLayout>
  );
}
