import { useEffect, useState, type ChangeEvent } from 'react';
import { ApiError } from '../../api/client';
import type { ResumeParseResponse, ResumeResponse } from '../../api/models';
import { resumeApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { UploadIcon } from '../../components/ui/Icons';
import { Badge } from '../../components/ui/Primitives';
import { OnboardingLayout } from './OnboardingLayout';

const MAX_BYTES = 5 * 1024 * 1024;

export function ResumeStep({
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
  const [resumes, setResumes] = useState<ResumeResponse[]>([]);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [parsingId, setParsingId] = useState<string | null>(null);
  const [parsed, setParsed] = useState<ResumeParseResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = async () => {
    try {
      const list = await resumeApi.list();
      setResumes(Array.isArray(list) ? list : []);
      const first = list?.[0];
      if (first && first.parseStatus === 'PARSED') {
        resumeApi.getParsed(first.id).then(setParsed).catch(() => {});
      }
    } catch {
      // ignore initial error
    }
  };

  useEffect(() => {
    load();
  }, []);

  const handleFileChange = (e: ChangeEvent<HTMLInputElement>) => {
    setError(null);
    const file = e.target.files?.[0];
    if (!file) return;
    const lower = file.name.toLowerCase();
    if (!lower.endsWith('.pdf') && !lower.endsWith('.docx') && !lower.endsWith('.doc')) {
      setError('Unsupported format. Please choose a PDF or DOCX file (legacy .doc cannot be parsed automatically).');
      return;
    }
    if (file.size > MAX_BYTES) {
      setError('File exceeds the 5 MB upload limit.');
      return;
    }
    setSelectedFile(file);
  };

  const handleUploadAndParse = async () => {
    if (!selectedFile) return;
    setError(null);
    setUploading(true);
    let uploaded: ResumeResponse | null = null;
    try {
      uploaded = await resumeApi.upload(selectedFile, true);
      setSelectedFile(null);
      await load();
      await refreshOnboardingStatus();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to upload resume.');
      setUploading(false);
      return;
    }
    setUploading(false);

    if (uploaded) {
      await handleParse(uploaded.id);
    }
  };

  const handleParse = async (id: string) => {
    setError(null);
    setParsingId(id);
    try {
      const res = await resumeApi.parse(id);
      setParsed(res);
      await load();
      await refreshOnboardingStatus();
    } catch (err) {
      setError(
        err instanceof ApiError
          ? `${err.message} Your uploaded resume is preserved; you can retry parsing.`
          : 'Parsing failed temporarily. Your uploaded resume is preserved; please retry.'
      );
    } finally {
      setParsingId(null);
    }
  };

  return (
    <OnboardingLayout
      stepIndex={5}
      title="Bring your experience to life."
      subtitle="Upload your resume (PDF or DOCX recommended) to personalize your job matches."
      direction={direction}
      onSignOut={onSignOut}
      onBack={onBack}
      onContinue={onNext}
      error={error}
    >
      <div className="jp-stack" style={{ gap: 20 }}>
        <label className="jp-dropzone">
          <input type="file" accept=".pdf,.docx,.doc" className="jp-sr-only" onChange={handleFileChange} />
          <UploadIcon size={22} style={{ color: 'var(--text-secondary)' }} />
          <span style={{ fontSize: 'var(--text-support)', fontWeight: 500, color: 'var(--text-primary)' }}>
            {selectedFile ? selectedFile.name : 'Choose a PDF or DOCX resume'}
          </span>
          <span style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
            {selectedFile
              ? `${(selectedFile.size / 1024).toFixed(1)} KB selected`
              : 'Max 5 MB · Legacy .doc can be stored but cannot be auto-parsed'}
          </span>
        </label>

        {selectedFile ? (
          <div className="jp-row">
            <Button variant="accent" loading={uploading} onClick={handleUploadAndParse}>
              Upload &amp; parse resume
            </Button>
            <Button variant="ghost" disabled={uploading} onClick={() => setSelectedFile(null)}>
              Remove selection
            </Button>
          </div>
        ) : null}

        {resumes.length > 0 ? (
          <div className="jp-stack" style={{ gap: 10 }}>
            {resumes.map((r) => (
              <div key={r.id} className="jp-card" style={{ padding: '14px 16px' }}>
                <div className="jp-row-between">
                  <div>
                    <div className="jp-row" style={{ gap: 8 }}>
                      <strong style={{ fontSize: 'var(--text-support)' }}>{r.fileName}</strong>
                      <Badge tone={r.parseStatus === 'PARSED' ? 'positive' : r.parseStatus === 'FAILED' ? 'warning' : 'neutral'}>
                        {r.parseStatus}
                      </Badge>
                    </div>
                    <p style={{ marginTop: 2, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                      {(r.fileSizeBytes / 1024).toFixed(1)} KB{r.primary ? ' · Primary' : ''}
                    </p>
                  </div>
                  <Button
                    variant="secondary"
                    size="sm"
                    loading={parsingId === r.id}
                    onClick={() => handleParse(r.id)}
                  >
                    {r.parseStatus === 'PARSED' ? 'Re-parse' : 'Retry parse'}
                  </Button>
                </div>
              </div>
            ))}
          </div>
        ) : null}

        {parsed?.parsedData ? (
          <div className="jp-card" style={{ padding: 16, background: 'rgba(48,209,88,0.05)', borderColor: 'rgba(48,209,88,0.28)' }}>
            <p style={{ fontSize: 'var(--text-support)', fontWeight: 500, color: '#4ade80', marginBottom: 8 }}>
              Resume parsed ({parsed.overallConfidence ?? 'OK'} confidence)
            </p>
            <div className="jp-row" style={{ gap: 6 }}>
              {parsed.parsedData.skills.slice(0, 12).map((sk) => (
                <Badge key={sk.normalizedName || sk.name} tone="positive">
                  {sk.name}
                </Badge>
              ))}
            </div>
            <p style={{ marginTop: 10, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
              Detected: {parsed.parsedData.educations.length} education · {parsed.parsedData.experiences.length} experience · {parsed.parsedData.projects.length} projects.
              Manual profile entries are never overwritten automatically.
            </p>
          </div>
        ) : null}
      </div>
    </OnboardingLayout>
  );
}
