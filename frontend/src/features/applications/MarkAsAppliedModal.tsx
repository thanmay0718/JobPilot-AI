import { useEffect, useState } from 'react';
import type { ResumeResponse } from '../../api/models';
import { resumeApi } from '../../api/services';
import { Button } from '../../components/ui/Button';
import { Modal } from '../../components/ui/Overlays';

export interface MarkAsAppliedFormValues {
  resumeId: string | null;
  appliedAt: string | null;
  referenceNumber: string | null;
  comment: string | null;
}

export function MarkAsAppliedModal({
  open,
  companyName,
  jobTitle,
  defaultResumeId,
  submitting,
  error,
  onCancel,
  onConfirm,
}: {
  open: boolean;
  companyName: string;
  jobTitle: string;
  defaultResumeId?: string | null;
  submitting: boolean;
  error?: string | null;
  onCancel: () => void;
  onConfirm: (values: MarkAsAppliedFormValues) => void;
}) {
  const [resumes, setResumes] = useState<ResumeResponse[]>([]);
  const [resumeId, setResumeId] = useState<string>(defaultResumeId ?? '');
  const [appliedDate, setAppliedDate] = useState<string>(() => new Date().toISOString().slice(0, 10));
  const [referenceNumber, setReferenceNumber] = useState('');
  const [comment, setComment] = useState('');

  useEffect(() => {
    if (!open) return;
    setAppliedDate(new Date().toISOString().slice(0, 10));
    setReferenceNumber('');
    setComment('');
    resumeApi
      .list()
      .then((list) => {
        setResumes(list);
        if (defaultResumeId) {
          setResumeId(defaultResumeId);
        } else {
          const primary = list.find((r) => r.primary) ?? list[0];
          setResumeId(primary?.id ?? '');
        }
      })
      .catch(() => setResumes([]));
  }, [open, defaultResumeId]);

  const handleSubmit = () => {
    let appliedAtIso: string | null = null;
    if (appliedDate) {
      const parsed = new Date(`${appliedDate}T12:00:00Z`);
      if (!Number.isNaN(parsed.getTime())) {
        appliedAtIso = parsed.toISOString();
      }
    }
    onConfirm({
      resumeId: resumeId || null,
      appliedAt: appliedAtIso,
      referenceNumber: referenceNumber.trim() || null,
      comment: comment.trim() || null,
    });
  };

  return (
    <Modal
      open={open}
      onClose={submitting ? () => {} : onCancel}
      title="Confirm external application"
      description="Have you already submitted this application through the employer's official portal?"
      footer={
        <div className="jp-row" style={{ gap: 8 }}>
          <Button variant="secondary" onClick={onCancel} disabled={submitting}>
            Cancel
          </Button>
          <Button variant="primary" loading={submitting} onClick={handleSubmit}>
            Confirm application
          </Button>
        </div>
      }
    >
      <div className="jp-stack" style={{ gap: 14 }}>
        <div
          style={{
            padding: '12px 14px',
            borderRadius: 'var(--radius-md)',
            background: 'var(--bg-secondary)',
            border: '1px solid var(--border-subtle)',
          }}
        >
          <p style={{ fontWeight: 600, color: 'var(--text-primary)' }}>{jobTitle}</p>
          <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', marginTop: 2 }}>
            {companyName}
          </p>
        </div>

        <div className="jp-form-grid-2" style={{ gap: 12 }}>
          <div className="jp-field">
            <label htmlFor="ma-date" className="jp-field__label">Application date</label>
            <input
              id="ma-date"
              type="date"
              className="jp-input"
              value={appliedDate}
              onChange={(e) => setAppliedDate(e.target.value)}
            />
          </div>

          <div className="jp-field">
            <label htmlFor="ma-ref" className="jp-field__label">Reference number (optional)</label>
            <input
              id="ma-ref"
              className="jp-input"
              placeholder="e.g. REQ-2026-1042"
              maxLength={120}
              value={referenceNumber}
              onChange={(e) => setReferenceNumber(e.target.value)}
            />
          </div>
        </div>

        {resumes.length > 0 ? (
          <div className="jp-field">
            <label htmlFor="ma-resume" className="jp-field__label">Resume submitted</label>
            <select
              id="ma-resume"
              className="jp-select"
              value={resumeId}
              onChange={(e) => setResumeId(e.target.value)}
            >
              <option value="">None specified</option>
              {resumes.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.fileName}{r.primary ? ' (Primary)' : ''}
                </option>
              ))}
            </select>
          </div>
        ) : null}

        <div className="jp-field">
          <label htmlFor="ma-notes" className="jp-field__label">Submission note (optional)</label>
          <textarea
            id="ma-notes"
            className="jp-input"
            rows={3}
            maxLength={2000}
            placeholder="Add any portal confirmation details or notes..."
            value={comment}
            onChange={(e) => setComment(e.target.value)}
          />
        </div>

        {error ? (
          <p style={{ fontSize: 'var(--text-support)', color: 'var(--accent-negative)' }}>{error}</p>
        ) : null}

        <p style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
          JobPilot AI never submits applications on your behalf. Confirming saves your historical resume and match snapshot.
        </p>
      </div>
    </Modal>
  );
}
