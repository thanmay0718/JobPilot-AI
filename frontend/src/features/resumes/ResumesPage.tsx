import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type { ResumeParseResponse, ResumeResponse } from '../../api/models';
import { resumeApi } from '../../api/services';
import { Button } from '../../components/ui/Button';
import { MatchRing } from '../../components/ui/MatchRing';
import { Modal } from '../../components/ui/Overlays';
import { Badge, EmptyState, ErrorState, SegmentedControl, Skeleton } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';
import {
  buildImprovementSuggestions,
  compareParsedResumes,
  evaluateAtsReadability,
  evaluateResumeHealth,
} from './resumeIntelligenceUtils';
import {
  BulletCoachPanel,
  JobSpecificAnalysisPanel,
  SkillEvidencePanel,
} from './ResumeIntelligencePanels';

type ResumeTab = 'overview' | 'library' | 'analysis' | 'jobAnalysis' | 'skillEvidence' | 'coach' | 'compare' | 'improvements';

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function formatDate(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
}

function parseStatusTone(status: string): 'positive' | 'warning' | 'negative' | 'neutral' {
  switch ((status || '').toUpperCase()) {
    case 'PARSED':
      return 'positive';
    case 'PENDING':
    case 'PARSING':
      return 'warning';
    case 'FAILED':
      return 'negative';
    default:
      return 'neutral';
  }
}

export function ResumesPage({
  initialJobId,
  onClearInitialJob,
  onNotify,
}: {
  initialJobId?: string | null;
  onClearInitialJob?: () => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const [tab, setTab] = useState<ResumeTab>(initialJobId ? 'jobAnalysis' : 'overview');

  useEffect(() => {
    if (initialJobId) {
      setTab('jobAnalysis');
    }
  }, [initialJobId]);
  const [resumes, setResumes] = useState<ResumeResponse[]>([]);
  const [parsedMap, setParsedMap] = useState<Record<string, ResumeParseResponse | null>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedId, setSelectedId] = useState<string>('');
  const [compareA, setCompareA] = useState<string>('');
  const [compareB, setCompareB] = useState<string>('');

  const [uploading, setUploading] = useState(false);
  const [parsingId, setParsingId] = useState<string | null>(null);
  const [primaryBusyId, setPrimaryBusyId] = useState<string | null>(null);
  const [primaryConfirmTarget, setPrimaryConfirmTarget] = useState<ResumeResponse | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<ResumeResponse | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [previewTarget, setPreviewTarget] = useState<ResumeResponse | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const previewUrlRef = useRef<string | null>(null);
  const previewSeqRef = useRef(0);

  const [renameTarget, setRenameTarget] = useState<ResumeResponse | null>(null);
  const [renameDraft, setRenameDraft] = useState('');
  const [renameBusy, setRenameBusy] = useState(false);

  const [versionUploadTarget, setVersionUploadTarget] = useState<ResumeResponse | null>(null);
  const [versionNotes, setVersionNotes] = useState('');
  const [versionFile, setVersionFile] = useState<File | null>(null);
  const [versionUploading, setVersionUploading] = useState(false);

  const [historyTarget, setHistoryTarget] = useState<ResumeResponse | null>(null);
  const [historyVersions, setHistoryVersions] = useState<ResumeResponse[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // Strictly revoke temporary object URLs and invalidate pending preview requests on unmount.
  useEffect(() => {
    return () => {
      previewSeqRef.current += 1;
      if (previewUrlRef.current) {
        URL.revokeObjectURL(previewUrlRef.current);
        previewUrlRef.current = null;
      }
    };
  }, []);

  const closePreview = () => {
    previewSeqRef.current += 1;
    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = null;
    }
    setPreviewUrl(null);
    setPreviewTarget(null);
    setPreviewLoading(false);
  };

  const openPreview = async (resume: ResumeResponse) => {
    const seq = ++previewSeqRef.current;
    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = null;
    }
    setPreviewUrl(null);
    setPreviewTarget(resume);
    setPreviewLoading(true);
    try {
      const blob = await resumeApi.downloadBlob(resume.id);
      if (seq !== previewSeqRef.current) {
        // Stale response for closed or replaced preview: discard silently without touching active state.
        return;
      }
      const url = URL.createObjectURL(blob);
      previewUrlRef.current = url;
      setPreviewUrl(url);
    } catch (err) {
      if (seq !== previewSeqRef.current) return;
      onNotify(err instanceof ApiError ? err.message : 'Unable to preview resume.', 'negative');
    } finally {
      if (seq === previewSeqRef.current) {
        setPreviewLoading(false);
      }
    }
  };

  const openRenameModal = (resume: ResumeResponse) => {
    setRenameTarget(resume);
    setRenameDraft(resume.displayName || resume.fileName);
  };

  const handleRenameSubmit = async () => {
    if (!renameTarget || renameBusy) return;
    const trimmed = renameDraft.trim();
    if (!trimmed) {
      onNotify('Display name cannot be blank.', 'warning');
      return;
    }
    setRenameBusy(true);
    try {
      const updated = await resumeApi.rename(renameTarget.id, trimmed);
      setResumes((prev) =>
        prev.map((r) =>
          (r.collectionId && r.collectionId === updated.collectionId) || r.id === updated.id
            ? { ...r, displayName: updated.displayName }
            : r
        )
      );
      setRenameTarget(null);
      onNotify('Resume renamed.', 'positive');
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not rename resume.', 'negative');
    } finally {
      setRenameBusy(false);
    }
  };

  const openVersionHistory = async (resume: ResumeResponse) => {
    setHistoryTarget(resume);
    setHistoryVersions([]);
    setHistoryLoading(true);
    try {
      const list = await resumeApi.listVersions(resume.id);
      setHistoryVersions(list);
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not load version history.', 'negative');
    } finally {
      setHistoryLoading(false);
    }
  };

  const handleUploadNewVersion = async () => {
    if (!versionUploadTarget || !versionFile || versionUploading) return;
    const colId = versionUploadTarget.collectionId || versionUploadTarget.id;
    setVersionUploading(true);
    try {
      const created = await resumeApi.uploadVersion(colId, versionFile, versionNotes);
      onNotify(`Uploaded v${created.versionNumber ?? '?'} of ${created.displayName || created.fileName}.`, 'positive');
      setVersionUploadTarget(null);
      setVersionFile(null);
      setVersionNotes('');
      try {
        const parsed = await resumeApi.parse(created.id);
        setParsedMap((prev) => ({ ...prev, [created.id]: parsed }));
      } catch {
        // Non-fatal: user can retry parsing explicitly.
      }
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not upload new version.', 'negative');
    } finally {
      setVersionUploading(false);
    }
  };

  const handleDownload = async (resume: ResumeResponse) => {
    try {
      const blob = await resumeApi.downloadBlob(resume.id);
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = resume.fileName;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to download resume.', 'negative');
    }
  };

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await resumeApi.list();
      setResumes(list);
      const primary = list.find((r) => r.primary) ?? list[0];
      if (primary && !selectedId) setSelectedId(primary.id);
      if (list[0] && !compareA) setCompareA(list[0].id);
      if (list[1] && !compareB) setCompareB(list[1].id);

      const nextParsed: Record<string, ResumeParseResponse | null> = {};
      await Promise.all(
        list.map(async (r) => {
          try {
            nextParsed[r.id] = await resumeApi.getParsed(r.id);
          } catch {
            nextParsed[r.id] = null;
          }
        })
      );
      setParsedMap(nextParsed);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to load resumes.');
    } finally {
      setLoading(false);
    }
  }, [selectedId, compareA, compareB]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const primaryResume = useMemo(() => resumes.find((r) => r.primary) ?? null, [resumes]);
  const activeResume = useMemo(
    () => resumes.find((r) => r.id === selectedId) ?? primaryResume ?? resumes[0] ?? null,
    [resumes, selectedId, primaryResume]
  );
  const activeParsed = activeResume ? parsedMap[activeResume.id] ?? null : null;
  const activeHealth = useMemo(() => evaluateResumeHealth(activeParsed), [activeParsed]);
  const activeAtsChecks = useMemo(() => evaluateAtsReadability(activeParsed), [activeParsed]);
  const activeSuggestions = useMemo(() => buildImprovementSuggestions(activeParsed), [activeParsed]);

  const comparison = useMemo(
    () => compareParsedResumes(parsedMap[compareA] ?? null, parsedMap[compareB] ?? null),
    [parsedMap, compareA, compareB]
  );

  const handleUploadFile = async (file: File | null) => {
    if (!file || uploading) return;
    setUploading(true);
    try {
      const created = await resumeApi.upload(file, resumes.length === 0);
      onNotify(`Uploaded ${created.fileName}. Starting analysis…`, 'positive');
      setResumes((prev) => [created, ...prev]);
      setSelectedId(created.id);
      setParsingId(created.id);
      try {
        const parsed = await resumeApi.parse(created.id);
        setParsedMap((prev) => ({ ...prev, [created.id]: parsed }));
        onNotify(
          parsed.parseStatus === 'PARSED'
            ? 'Resume parsed successfully.'
            : parsed.errorSummary || 'Resume uploaded, parsing failed.',
          parsed.parseStatus === 'PARSED' ? 'positive' : 'warning'
        );
      } catch {
        onNotify('Resume uploaded, but parsing is temporarily unavailable. You can retry anytime.', 'warning');
      } finally {
        setParsingId(null);
      }
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not upload resume.', 'negative');
    } finally {
      setUploading(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  };

  const handleParse = async (resumeId: string) => {
    if (parsingId) return;
    setParsingId(resumeId);
    try {
      const parsed = await resumeApi.parse(resumeId);
      setParsedMap((prev) => ({ ...prev, [resumeId]: parsed }));
      onNotify(
        parsed.parseStatus === 'PARSED' ? 'Analysis completed.' : parsed.errorSummary || 'Parsing failed.',
        parsed.parseStatus === 'PARSED' ? 'positive' : 'warning'
      );
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Resume processing is temporarily unavailable.', 'warning');
    } finally {
      setParsingId(null);
    }
  };

  const handleSetPrimary = async (resumeId: string) => {
    if (primaryBusyId) return;
    setPrimaryBusyId(resumeId);
    try {
      await resumeApi.setPrimary(resumeId);
      onNotify('Primary resume updated. Previous matches marked for refresh.', 'positive');
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not update primary resume.', 'negative');
    } finally {
      setPrimaryBusyId(null);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget || deleteBusy) return;
    setDeleteBusy(true);
    try {
      await resumeApi.remove(deleteTarget.id);
      setResumes((prev) => prev.filter((r) => r.id !== deleteTarget.id));
      setDeleteTarget(null);
      onNotify('Resume deleted.', 'default');
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not delete resume.', 'negative');
    } finally {
      setDeleteBusy(false);
    }
  };

  const totalSkillsExtracted = activeParsed?.parsedData?.skills?.length ?? 0;

  return (
    <div className="jp-reveal">
      <input
        ref={fileInputRef}
        type="file"
        accept=".pdf,.docx,.doc"
        style={{ display: 'none' }}
        onChange={(e) => void handleUploadFile(e.target.files?.[0] ?? null)}
      />

      <div className="jp-hero-row" style={{ marginBottom: 20, gap: 16 }}>
        <div>
          <h2 className="jp-page-title">Resume Intelligence</h2>
          <p className="jp-page-subtitle">
            Manage multiple resumes, inspect structured extraction, evaluate health & readability, and compare versions.
          </p>
        </div>
        <Button variant="primary" size="sm" loading={uploading} onClick={() => fileInputRef.current?.click()}>
          Upload resume
        </Button>
      </div>

      {/* KPI Strip */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12, marginBottom: 20 }}>
        {[
          { label: 'Total resumes', value: resumes.length },
          { label: 'Primary status', value: primaryResume ? primaryResume.parseStatus : 'None' },
          { label: 'Health score', value: activeHealth.overallScore != null ? `${activeHealth.overallScore}%` : '—' },
          { label: 'Skills extracted', value: activeParsed?.parseStatus === 'PARSED' ? totalSkillsExtracted : '—' },
          { label: 'Suggestions', value: activeSuggestions.length },
        ].map((kpi) => (
          <div key={kpi.label} className="jp-card" style={{ padding: '14px 16px' }}>
            <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>{kpi.label}</p>
            <p className="jp-tabular" style={{ marginTop: 4, fontSize: '1.35rem', fontWeight: 600 }}>{kpi.value}</p>
          </div>
        ))}
      </div>

      {/* Tabs */}
      <div style={{ marginBottom: 20, overflowX: 'auto' }}>
        <SegmentedControl
          label="Resume Intelligence section"
          value={tab}
          onChange={setTab}
          options={[
            { value: 'overview', label: 'Overview' },
            { value: 'library', label: 'My Resumes' },
            { value: 'analysis', label: 'Analysis & ATS' },
            { value: 'jobAnalysis', label: 'Job Analysis' },
            { value: 'skillEvidence', label: 'Skill Evidence' },
            { value: 'coach', label: 'Coach' },
            { value: 'compare', label: 'Compare' },
            { value: 'improvements', label: 'Improvements' },
          ]}
        />
      </div>

      {error ? (
        <ErrorState title="Could not load resumes" description={error} onRetry={loadAll} />
      ) : loading ? (
        <div className="jp-stack" style={{ gap: 12 }}>
          <Skeleton width="100%" height={120} />
          <Skeleton width="100%" height={80} />
        </div>
      ) : resumes.length === 0 ? (
        <EmptyState
          title="No resumes uploaded yet"
          description="Upload a text-based PDF or DOCX resume to unlock structured extraction, health scoring, and matching."
          actionLabel="Upload resume"
          onAction={() => fileInputRef.current?.click()}
        />
      ) : tab === 'jobAnalysis' ? (
        <JobSpecificAnalysisPanel
          resumes={resumes}
          selectedId={selectedId || primaryResume?.id || resumes[0]?.id || ''}
          onSelectResume={setSelectedId}
          initialJobId={initialJobId}
          onNotify={(msg, tone) => {
            onNotify(msg, tone);
            onClearInitialJob?.();
          }}
        />
      ) : tab === 'skillEvidence' ? (
        <SkillEvidencePanel parsed={activeParsed} onNotify={onNotify} />
      ) : tab === 'coach' ? (
        <BulletCoachPanel parsed={activeParsed} onNotify={onNotify} />
      ) : tab === 'overview' ? (
        <TiltCard className="jp-card jp-card--elevated">
          <div style={{ padding: 24 }}>
            <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 18, flexWrap: 'wrap' }}>
              <div>
                <div className="jp-row" style={{ gap: 8 }}>
                  {activeResume?.primary ? <Badge tone="accent">Primary resume</Badge> : null}
                  {activeResume ? <Badge tone={parseStatusTone(activeResume.parseStatus)}>{activeResume.parseStatus}</Badge> : null}
                </div>
                <h3 style={{ marginTop: 10, fontSize: '1.3rem', fontWeight: 600 }}>{activeResume?.fileName}</h3>
                <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                  {activeHealth.summary}
                </p>
                <p style={{ marginTop: 6, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                  Uploaded {formatDate(activeResume?.uploadedAt)} · {activeResume ? formatBytes(activeResume.fileSizeBytes) : ''}
                  {activeParsed?.parserVersion ? ` · Parser v${activeParsed.parserVersion}` : ''}
                </p>
              </div>
              {activeHealth.overallScore != null ? (
                <MatchRing score={activeHealth.overallScore} size={86} />
              ) : null}
            </div>

            <div className="jp-row" style={{ marginTop: 18, gap: 8, flexWrap: 'wrap' }}>
              {activeResume ? (
                <Button variant="primary" size="sm" loading={parsingId === activeResume.id} onClick={() => handleParse(activeResume.id)}>
                  {activeResume.parseStatus === 'PARSED' ? 'Re-analyze' : 'Retry parsing'}
                </Button>
              ) : null}
              <Button variant="secondary" size="sm" onClick={() => setTab('analysis')}>View analysis</Button>
              <Button variant="secondary" size="sm" onClick={() => setTab('improvements')}>View improvements</Button>
            </div>
          </div>
        </TiltCard>
      ) : tab === 'library' ? (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(300px, 1fr))', gap: 14 }}>
          {resumes.map((r) => {
            const p = parsedMap[r.id] ?? null;
            const h = evaluateResumeHealth(p);
            return (
              <div key={r.id} className="jp-card" style={{ padding: 20, borderColor: r.primary ? 'var(--accent-primary)' : undefined }}>
                <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 10 }}>
                  <div style={{ minWidth: 0 }}>
                    <h3 style={{ fontWeight: 600, fontSize: '0.98rem', wordBreak: 'break-word' }}>{r.displayName || r.fileName}</h3>
                    <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)', marginTop: 2 }}>
                      {r.fileName} · {formatBytes(r.fileSizeBytes)} · {formatDate(r.uploadedAt)}
                    </p>
                  </div>
                  {h.overallScore != null ? (
                    <Badge tone={h.overallScore >= 80 ? 'positive' : 'warning'}>{h.overallScore}%</Badge>
                  ) : null}
                </div>
                <div className="jp-row" style={{ marginTop: 10, gap: 6, flexWrap: 'wrap' }}>
                  <Badge tone="neutral">v{r.versionNumber ?? 1}</Badge>
                  {r.primary ? <Badge tone="accent">Primary</Badge> : null}
                  <Badge tone={parseStatusTone(r.parseStatus)}>{r.parseStatus}</Badge>
                </div>
                <div className="jp-row" style={{ marginTop: 16, gap: 6, flexWrap: 'wrap' }}>
                  <Button variant="secondary" size="sm" onClick={() => void openPreview(r)}>
                    Preview
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => void openVersionHistory(r)}>
                    Versions
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => { setVersionUploadTarget(r); setVersionFile(null); setVersionNotes(''); }}>
                    New version
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => openRenameModal(r)}>
                    Rename
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => void handleDownload(r)}>
                    Download
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => { setSelectedId(r.id); setTab('analysis'); }}>
                    Analyze
                  </Button>
                  <Button variant="ghost" size="sm" loading={parsingId === r.id} onClick={() => handleParse(r.id)}>
                    {r.parseStatus === 'PARSED' ? 'Re-parse' : 'Retry'}
                  </Button>
                  {!r.primary ? (
                    <Button variant="ghost" size="sm" loading={primaryBusyId === r.id} onClick={() => setPrimaryConfirmTarget(r)}>
                      Set primary
                    </Button>
                  ) : null}
                  <Button variant="ghost" size="sm" onClick={() => setDeleteTarget(r)}>
                    Delete
                  </Button>
                </div>
              </div>
            );
          })}
        </div>
      ) : tab === 'analysis' ? (
        <div className="jp-stack" style={{ gap: 18 }}>
          <div className="jp-card" style={{ padding: 20 }}>
            <h3 style={{ fontSize: '1.05rem', fontWeight: 600, marginBottom: 12 }}>Resume health rubric ({activeHealth.version})</h3>
            {activeHealth.dimensions.length === 0 ? (
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>{activeHealth.summary}</p>
            ) : (
              <div className="jp-stack" style={{ gap: 12 }}>
                {activeHealth.dimensions.map((d) => (
                  <div key={d.key}>
                    <div className="jp-row-between" style={{ fontSize: 'var(--text-label)', marginBottom: 4 }}>
                      <span style={{ color: 'var(--text-primary)' }}>{d.label} <span style={{ color: 'var(--text-muted)' }}>({d.weight}%)</span></span>
                      <span className="jp-tabular" style={{ color: 'var(--text-secondary)' }}>{d.score != null ? `${d.score}%` : 'Unavailable'}</span>
                    </div>
                    <div style={{ height: 5, borderRadius: 99, background: 'var(--surface-hover)', overflow: 'hidden' }}>
                      {d.score != null ? (
                        <div style={{ height: '100%', width: `${d.score}%`, background: d.score >= 75 ? 'var(--accent-positive)' : d.score >= 50 ? 'var(--accent-primary)' : 'var(--accent-warning)' }} />
                      ) : null}
                    </div>
                    <p style={{ fontSize: '0.72rem', color: 'var(--text-muted)', marginTop: 3 }}>{d.evidence}</p>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="jp-card" style={{ padding: 20 }}>
            <h3 style={{ fontSize: '1.05rem', fontWeight: 600, marginBottom: 4 }}>Internal ATS readability checks</h3>
            <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)', marginBottom: 12 }}>
              Reflects only observable extraction evidence — does not imply acceptance by external ATS systems.
            </p>
            <div className="jp-stack" style={{ gap: 8 }}>
              {activeAtsChecks.map((c) => (
                <div key={c.id} className="jp-row-between" style={{ padding: '10px 12px', borderRadius: 'var(--radius-sm)', background: 'var(--bg-secondary)', gap: 10 }}>
                  <div>
                    <p style={{ fontWeight: 500, fontSize: 'var(--text-support)' }}>{c.label}</p>
                    <p style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>{c.detail}</p>
                  </div>
                  <Badge tone={c.status === 'PASS' ? 'positive' : c.status === 'ISSUE' ? 'warning' : 'neutral'}>{c.status}</Badge>
                </div>
              ))}
            </div>
          </div>

          {activeParsed?.parsedData ? (
            <div className="jp-card" style={{ padding: 20 }}>
              <h3 style={{ fontSize: '1.05rem', fontWeight: 600, marginBottom: 10 }}>Extracted skills</h3>
              <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                {(activeParsed.parsedData.skills ?? []).length === 0 ? (
                  <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-muted)' }}>No skills extracted.</p>
                ) : (
                  activeParsed.parsedData.skills.map((s) => (
                    <Badge key={s.normalizedName || s.name} tone="accent">{s.normalizedName || s.name}</Badge>
                  ))
                )}
              </div>
            </div>
          ) : null}
        </div>
      ) : tab === 'compare' ? (
        resumes.length < 2 ? (
          <EmptyState
            title="Upload a second resume to compare"
            description="Compare two versions or role-specific resumes side by side to review skill and health differences."
            actionLabel="Upload resume"
            onAction={() => fileInputRef.current?.click()}
          />
        ) : (
          <div className="jp-stack" style={{ gap: 16 }}>
            <div className="jp-card jp-form-grid-2" style={{ padding: 16, gap: 12 }}>
              <select className="jp-select" aria-label="Resume A" value={compareA} onChange={(e) => setCompareA(e.target.value)}>
                {resumes.map((r) => <option key={r.id} value={r.id}>{r.fileName}</option>)}
              </select>
              <select className="jp-select" aria-label="Resume B" value={compareB} onChange={(e) => setCompareB(e.target.value)}>
                {resumes.map((r) => <option key={r.id} value={r.id}>{r.fileName}</option>)}
              </select>
            </div>

            <div className="jp-card" style={{ padding: 20 }}>
              <div className="jp-form-grid-2" style={{ gap: 14, marginBottom: 16 }}>
                <div>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>Health score A</p>
                  <p className="jp-tabular" style={{ fontSize: '1.6rem', fontWeight: 600 }}>{comparison.healthA != null ? `${comparison.healthA}%` : '—'}</p>
                </div>
                <div>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>Health score B</p>
                  <p className="jp-tabular" style={{ fontSize: '1.6rem', fontWeight: 600 }}>{comparison.healthB != null ? `${comparison.healthB}%` : '—'}</p>
                </div>
              </div>
              <div className="jp-stack" style={{ gap: 10, fontSize: 'var(--text-support)' }}>
                <div>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)', marginBottom: 4 }}>Skills added in B</p>
                  <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                    {comparison.addedSkills.length === 0 ? <span style={{ color: 'var(--text-muted)' }}>None</span> : comparison.addedSkills.map((s) => <Badge key={s} tone="positive">+ {s}</Badge>)}
                  </div>
                </div>
                <div>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)', marginBottom: 4 }}>Skills only in A</p>
                  <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                    {comparison.removedSkills.length === 0 ? <span style={{ color: 'var(--text-muted)' }}>None</span> : comparison.removedSkills.map((s) => <Badge key={s} tone="warning">− {s}</Badge>)}
                  </div>
                </div>
              </div>
            </div>
          </div>
        )
      ) : (
        <div className="jp-stack" style={{ gap: 12 }}>
          {activeSuggestions.map((s) => (
            <div key={s.id} className="jp-card" style={{ padding: 18 }}>
              <div className="jp-row-between" style={{ marginBottom: 6 }}>
                <span style={{ fontWeight: 600 }}>{s.section}</span>
                <Badge tone={s.priority === 'HIGH' ? 'warning' : s.priority === 'RECOMMENDED' ? 'accent' : 'neutral'}>{s.priority}</Badge>
              </div>
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-primary)' }}>{s.issue}</p>
              <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)', marginTop: 4 }}>{s.action}</p>
            </div>
          ))}
        </div>
      )}

      <Modal
        open={Boolean(renameTarget)}
        onClose={() => setRenameTarget(null)}
        title="Rename resume"
        description="Updates the display label only. Original uploaded filename and stored file remain unchanged."
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setRenameTarget(null)}>Cancel</Button>
            <Button variant="primary" loading={renameBusy} onClick={handleRenameSubmit}>Save name</Button>
          </div>
        }
      >
        <div className="jp-field">
          <label htmlFor="rn-name" className="jp-field__label">Display name (max 120 chars)</label>
          <input
            id="rn-name"
            className="jp-input"
            maxLength={120}
            value={renameDraft}
            onChange={(e) => setRenameDraft(e.target.value)}
          />
          <p style={{ fontSize: '0.74rem', color: 'var(--text-muted)', marginTop: 4 }}>
            Original file: {renameTarget?.fileName}
          </p>
        </div>
      </Modal>

      <Modal
        open={Boolean(versionUploadTarget)}
        onClose={() => setVersionUploadTarget(null)}
        title="Upload new resume version"
        description={versionUploadTarget ? `Adding next version to "${versionUploadTarget.displayName || versionUploadTarget.fileName}" (current: v${versionUploadTarget.versionNumber ?? 1}). Existing primary is preserved.` : undefined}
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setVersionUploadTarget(null)}>Cancel</Button>
            <Button variant="primary" loading={versionUploading} disabled={!versionFile} onClick={handleUploadNewVersion}>
              Upload version
            </Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 12 }}>
          <div className="jp-field">
            <label htmlFor="uv-file" className="jp-field__label">Document (PDF or DOCX)</label>
            <input
              id="uv-file"
              type="file"
              accept=".pdf,.docx,.doc"
              className="jp-input"
              onChange={(e) => setVersionFile(e.target.files?.[0] ?? null)}
            />
          </div>
          <div className="jp-field">
            <label htmlFor="uv-notes" className="jp-field__label">Change notes (optional)</label>
            <textarea
              id="uv-notes"
              className="jp-input"
              rows={3}
              maxLength={1000}
              placeholder="e.g. Added internship experience and updated backend project metrics"
              value={versionNotes}
              onChange={(e) => setVersionNotes(e.target.value)}
            />
          </div>
        </div>
      </Modal>

      <Modal
        open={Boolean(historyTarget)}
        onClose={() => setHistoryTarget(null)}
        title={historyTarget ? `Version history — ${historyTarget.displayName || historyTarget.fileName}` : 'Version history'}
        description="Deleted version numbers are never reused. Restoring an earlier version preserves historical application snapshots."
        footer={<Button variant="primary" onClick={() => setHistoryTarget(null)}>Close</Button>}
      >
        {historyLoading ? (
          <Skeleton width="100%" height={120} />
        ) : historyVersions.length === 0 ? (
          <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-muted)' }}>No versions found.</p>
        ) : (
          <ol style={{ listStyle: 'none', padding: 0, margin: 0, display: 'flex', flexDirection: 'column', gap: 12 }}>
            {historyVersions.map((v) => (
              <li key={v.id} style={{ padding: '12px 14px', borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)', border: `1px solid ${v.primary ? 'var(--accent-primary)' : 'var(--border-subtle)'}` }}>
                <div className="jp-row-between" style={{ gap: 8, flexWrap: 'wrap' }}>
                  <div className="jp-row" style={{ gap: 6 }}>
                    <Badge tone="neutral">v{v.versionNumber ?? 1}</Badge>
                    {v.primary ? <Badge tone="accent">Primary</Badge> : null}
                    <Badge tone={parseStatusTone(v.parseStatus)}>{v.parseStatus}</Badge>
                  </div>
                  <span style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>{formatDate(v.uploadedAt)}</span>
                </div>
                <p style={{ marginTop: 6, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>{v.fileName}</p>
                {v.changeNotes ? (
                  <p style={{ marginTop: 4, fontSize: '0.78rem', color: 'var(--text-primary)' }}>{v.changeNotes}</p>
                ) : null}
                <div className="jp-row" style={{ marginTop: 10, gap: 6, flexWrap: 'wrap' }}>
                  <Button variant="secondary" size="sm" onClick={() => { setHistoryTarget(null); void openPreview(v); }}>Preview</Button>
                  <Button variant="ghost" size="sm" onClick={() => void handleDownload(v)}>Download</Button>
                  {!v.primary ? (
                    <Button variant="ghost" size="sm" onClick={() => { setHistoryTarget(null); setPrimaryConfirmTarget(v); }}>Restore as primary</Button>
                  ) : null}
                </div>
              </li>
            ))}
          </ol>
        )}
      </Modal>

      <Modal
        open={Boolean(primaryConfirmTarget)}
        onClose={() => setPrimaryConfirmTarget(null)}
        title="Change primary resume?"
        description="Changing your primary resume marks previous latest matches for refresh. Historical application snapshots remain unchanged."
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setPrimaryConfirmTarget(null)}>Cancel</Button>
            <Button
              variant="primary"
              loading={Boolean(primaryConfirmTarget && primaryBusyId === primaryConfirmTarget.id)}
              onClick={() => {
                if (!primaryConfirmTarget) return;
                const id = primaryConfirmTarget.id;
                setPrimaryConfirmTarget(null);
                void handleSetPrimary(id);
              }}
            >
              Confirm primary
            </Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 8, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
          <p>Current primary: <strong style={{ color: 'var(--text-primary)' }}>{primaryResume?.fileName || 'None'}</strong></p>
          <p>Proposed primary: <strong style={{ color: 'var(--text-primary)' }}>{primaryConfirmTarget?.fileName}</strong> ({primaryConfirmTarget?.parseStatus})</p>
          {primaryConfirmTarget && primaryConfirmTarget.parseStatus !== 'PARSED' ? (
            <p style={{ color: 'var(--accent-warning)', fontSize: 'var(--text-label)' }}>
              Warning: This resume is not yet successfully parsed. Recommendations may degrade until parsing succeeds.
            </p>
          ) : null}
        </div>
      </Modal>

      <Modal
        open={Boolean(previewTarget)}
        onClose={closePreview}
        title={previewTarget?.fileName || 'Resume preview'}
        description={previewTarget ? `${formatBytes(previewTarget.fileSizeBytes)} · ${previewTarget.contentType}` : undefined}
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            {previewTarget ? (
              <Button variant="secondary" onClick={() => void handleDownload(previewTarget)}>
                Download
              </Button>
            ) : null}
            <Button variant="primary" onClick={closePreview}>Close</Button>
          </div>
        }
      >
        {previewLoading ? (
          <Skeleton width="100%" height={360} />
        ) : previewTarget?.contentType === 'application/pdf' && previewUrl ? (
          <iframe
            title={`Preview ${previewTarget.fileName}`}
            src={previewUrl}
            style={{ width: '100%', height: 480, border: '1px solid var(--border-subtle)', borderRadius: 'var(--radius-md)', background: '#fff' }}
          />
        ) : (
          <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
            Inline browser preview is supported for PDF files. Click <strong>Download</strong> to open this document locally, or view extracted sections in <strong>Analysis & ATS</strong>.
          </p>
        )}
      </Modal>

      <Modal
        open={Boolean(deleteTarget)}
        onClose={() => setDeleteTarget(null)}
        title="Delete resume?"
        description="Historical application snapshots remain preserved even after removing a resume file."
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setDeleteTarget(null)}>Cancel</Button>
            <Button variant="primary" loading={deleteBusy} onClick={handleConfirmDelete}>Delete resume</Button>
          </div>
        }
      >
        <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
          {deleteTarget ? `${deleteTarget.fileName}${deleteTarget.primary ? ' (currently primary)' : ''}` : ''}
        </p>
      </Modal>
    </div>
  );
}
