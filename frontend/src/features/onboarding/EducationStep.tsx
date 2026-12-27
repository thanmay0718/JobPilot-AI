import { useEffect, useState } from 'react';
import { ApiError } from '../../api/client';
import type { AcademicScoreScale, EducationResponse } from '../../api/models';
import { educationApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { Badge } from '../../components/ui/Primitives';
import { OnboardingLayout } from './OnboardingLayout';

export function EducationStep({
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
  const [items, setItems] = useState<EducationResponse[]>([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);

  const [institutionName, setInstitutionName] = useState('');
  const [degree, setDegree] = useState('');
  const [fieldOfStudy, setFieldOfStudy] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [current, setCurrent] = useState(false);
  const [gradeValue, setGradeValue] = useState('');
  const [gradeScale, setGradeScale] = useState<AcademicScoreScale>('CGPA_10');

  const load = async () => {
    try {
      const list = await educationApi.list();
      setItems(Array.isArray(list) ? list : []);
    } catch {
      // Non-fatal on mount.
    }
  };

  useEffect(() => {
    load();
  }, []);

  const resetForm = () => {
    setEditingId(null);
    setInstitutionName('');
    setDegree('');
    setFieldOfStudy('');
    setStartDate('');
    setEndDate('');
    setCurrent(false);
    setGradeValue('');
  };

  const handleAddOrUpdate = async () => {
    setError(null);
    if (!institutionName.trim() || !degree.trim()) {
      setError('Institution name and degree are required.');
      return;
    }
    if (!current && startDate && endDate && endDate < startDate) {
      setError('End date cannot be earlier than start date.');
      return;
    }
    setSaving(true);
    try {
      const payload = {
        institutionName: institutionName.trim(),
        degree: degree.trim(),
        fieldOfStudy: fieldOfStudy.trim() || null,
        startDate: startDate || null,
        endDate: current ? null : endDate || null,
        current,
        gradeValue: gradeValue.trim() ? Number(gradeValue.trim()) : null,
        gradeScale: gradeValue.trim() ? gradeScale : null,
      };
      if (editingId) {
        await educationApi.update(editingId, payload);
      } else {
        await educationApi.create(payload);
      }
      resetForm();
      await load();
      await refreshOnboardingStatus();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to save education record.');
    } finally {
      setSaving(false);
    }
  };

  const handleEdit = (item: EducationResponse) => {
    setEditingId(item.id);
    setInstitutionName(item.institutionName);
    setDegree(item.degree);
    setFieldOfStudy(item.fieldOfStudy ?? '');
    setStartDate(item.startDate ?? '');
    setEndDate(item.endDate ?? '');
    setCurrent(item.current);
    setGradeValue(item.gradeValue != null ? String(item.gradeValue) : '');
    if (item.gradeScale) setGradeScale(item.gradeScale);
  };

  const handleDelete = async (id: string) => {
    if (!window.confirm('Remove this education entry?')) return;
    try {
      await educationApi.remove(id);
      await load();
      await refreshOnboardingStatus();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to remove education entry.');
    }
  };

  return (
    <OnboardingLayout
      stepIndex={2}
      title="Your education."
      subtitle="Add your degree history so JobPilot can evaluate graduation eligibility accurately."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={onNext}
      error={error}
    >
      <div className="jp-stack" style={{ gap: 20 }}>
        {items.length > 0 ? (
          <div className="jp-stack" style={{ gap: 10 }}>
            {items.map((item) => (
              <div key={item.id} className="jp-card" style={{ padding: '14px 16px' }}>
                <div className="jp-row-between" style={{ alignItems: 'flex-start' }}>
                  <div>
                    <div className="jp-row" style={{ gap: 8 }}>
                      <strong style={{ fontSize: 'var(--text-support)' }}>{item.degree}</strong>
                      {item.current ? <Badge tone="accent">Currently pursuing</Badge> : null}
                    </div>
                    <p style={{ marginTop: 2, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                      {item.institutionName}
                      {item.fieldOfStudy ? ` · ${item.fieldOfStudy}` : ''}
                    </p>
                  </div>
                  <div className="jp-row" style={{ gap: 4 }}>
                    <Button variant="ghost" size="sm" onClick={() => handleEdit(item)}>Edit</Button>
                    <Button variant="destructive" size="sm" onClick={() => handleDelete(item.id)}>Remove</Button>
                  </div>
                </div>
              </div>
            ))}
          </div>
        ) : null}

        <div className="jp-stack" style={{ gap: 14 }}>
          <div className="jp-form-grid-2">
            <div className="jp-field">
              <label htmlFor="ed-inst" className="jp-field__label">Institution</label>
              <input id="ed-inst" className="jp-input" placeholder="e.g. NIT Warangal" value={institutionName} onChange={(e) => setInstitutionName(e.target.value)} />
            </div>
            <div className="jp-field">
              <label htmlFor="ed-deg" className="jp-field__label">Degree</label>
              <input id="ed-deg" className="jp-input" placeholder="e.g. B.Tech" value={degree} onChange={(e) => setDegree(e.target.value)} />
            </div>
          </div>

          <div className="jp-field">
            <label htmlFor="ed-field" className="jp-field__label">Field of study (optional)</label>
            <input id="ed-field" className="jp-input" placeholder="Computer Science & Engineering" value={fieldOfStudy} onChange={(e) => setFieldOfStudy(e.target.value)} />
          </div>

          <div className="jp-form-grid-2">
            <div className="jp-field">
              <label htmlFor="ed-start" className="jp-field__label">Start date (optional)</label>
              <input id="ed-start" type="date" className="jp-input" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
            </div>
            <div className="jp-field">
              <label htmlFor="ed-end" className="jp-field__label">Completion date</label>
              <input id="ed-end" type="date" className="jp-input" disabled={current} value={current ? '' : endDate} onChange={(e) => setEndDate(e.target.value)} />
            </div>
          </div>

          <label className="jp-check">
            <input type="checkbox" checked={current} onChange={(e) => setCurrent(e.target.checked)} />
            <span>Currently pursuing this degree</span>
          </label>

          <div className="jp-form-grid-2">
            <div className="jp-field">
              <label htmlFor="ed-grade" className="jp-field__label">Grade / CGPA (optional)</label>
              <input id="ed-grade" type="number" step="0.01" min="0" className="jp-input" value={gradeValue} onChange={(e) => setGradeValue(e.target.value)} />
            </div>
            <div className="jp-field">
              <label htmlFor="ed-scale" className="jp-field__label">Scale</label>
              <select id="ed-scale" className="jp-select" value={gradeScale} onChange={(e) => setGradeScale(e.target.value as AcademicScoreScale)}>
                <option value="CGPA_10">CGPA (out of 10)</option>
                <option value="CGPA_4">CGPA (out of 4)</option>
                <option value="PERCENTAGE">Percentage (%)</option>
              </select>
            </div>
          </div>

          <div className="jp-row">
            <Button variant="secondary" loading={saving} onClick={handleAddOrUpdate}>
              {editingId ? 'Save changes' : 'Add education'}
            </Button>
            {editingId ? (
              <Button variant="ghost" onClick={resetForm}>Cancel edit</Button>
            ) : null}
          </div>
        </div>
      </div>
    </OnboardingLayout>
  );
}
