import { useEffect, useMemo, useRef, useState } from 'react';
import type {
  JobMatchAnalysisResponse,
  PublicJobSummaryItem,
  ResumeParseResponse,
  ResumeResponse,
  SkillCategory,
  SkillProficiencyLevel,
} from '../../api/models';
import { matchesApi, skillsApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { MatchRing } from '../../components/ui/MatchRing';
import { Modal } from '../../components/ui/Overlays';
import { Badge, EmptyState } from '../../components/ui/Primitives';
import { JobPicker } from './JobPicker';
import {
  analyzeBulletStatements,
  compareProfileResumeAndJobSkills,
  compareVersionScores,
} from './resumeEvidenceUtils';

function evidenceBadgeLabel(level: string): string {
  switch (level) {
    case 'PROJECT_EVIDENCE':
      return 'Project evidence';
    case 'EXPERIENCE_EVIDENCE':
      return 'Experience evidence';
    case 'EDUCATION_EVIDENCE':
      return 'Education evidence';
    case 'LISTED_ONLY':
      return 'Listed only';
    default:
      return 'Not detected';
  }
}

export function JobSpecificAnalysisPanel({
  resumes,
  selectedId,
  onSelectResume,
  initialJobId,
  onNotify,
}: {
  resumes: ResumeResponse[];
  selectedId: string;
  onSelectResume: (id: string) => void;
  initialJobId?: string | null;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const { user } = useAuth();
  const [selectedJobId, setSelectedJobId] = useState(initialJobId ?? '');
  const [selectedJobLabel, setSelectedJobLabel] = useState('');
  const [compareResumeId, setCompareResumeId] = useState('');
  const [result, setResult] = useState<JobMatchAnalysisResponse | null>(null);
  const [compareResult, setCompareResult] = useState<JobMatchAnalysisResponse | null>(null);
  const [analyzing, setAnalyzing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const seqRef = useRef(0);

  // Sync deep-linked job ID from other pages
  useEffect(() => {
    if (initialJobId) {
      setSelectedJobId(initialJobId);
    }
  }, [initialJobId]);

  // Strictly invalidate every in-flight request on context change, user switch, or unmount
  useEffect(() => {
    seqRef.current += 1;
    setResult(null);
    setCompareResult(null);
    setError(null);
    setAnalyzing(false);
    return () => {
      seqRef.current += 1;
    };
  }, [selectedJobId, selectedId, compareResumeId, user?.id]);

  const handleSelectJob = (job: PublicJobSummaryItem) => {
    setSelectedJobId(job.id);
    setSelectedJobLabel(`${job.title} — ${job.companyName}`);
  };

  const runAnalysis = async () => {
    if (!selectedJobId || !selectedId) return;
    const targetJobId = selectedJobId;
    const targetResumeId = selectedId;
    const targetCompareId = compareResumeId && compareResumeId !== selectedId ? compareResumeId : '';
    const seq = ++seqRef.current;

    setAnalyzing(true);
    setError(null);
    try {
      const primary = await matchesApi.analyzeJob(targetJobId, targetResumeId);
      if (seq !== seqRef.current) return;
      if (primary.jobId !== targetJobId || (primary.resumeId && primary.resumeId !== targetResumeId)) {
        return;
      }
      setResult(primary);

      if (targetCompareId) {
        const secondary = await matchesApi.analyzeJob(targetJobId, targetCompareId);
        if (seq !== seqRef.current) return;
        if (secondary.jobId !== targetJobId || (secondary.resumeId && secondary.resumeId !== targetCompareId)) {
          return;
        }
        setCompareResult(secondary);
      }
    } catch (err) {
      if (seq !== seqRef.current) return;
      const msg = err instanceof Error ? err.message : 'Unable to analyze resume against this job.';
      setError(msg);
      onNotify(msg, 'negative');
    } finally {
      if (seq === seqRef.current) setAnalyzing(false);
    }
  };

  const versionDiff = useMemo(() => {
    if (!result || !compareResult) return null;
    return compareVersionScores(
      result.matchScore,
      result.algorithmVersion,
      compareResult.matchScore,
      compareResult.algorithmVersion,
      result.jobId === compareResult.jobId
    );
  }, [result, compareResult]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
      <div className="jp-analytics__panel">
        <div className="jp-analytics__panel-head">
          <div>
            <h3 className="jp-analytics__panel-title">Job-Specific Resume Analyzer</h3>
            <p className="jp-analytics__panel-desc">
              Runs side-effect-free matching against the exact selected resume version. Never replaces your primary resume,
              saved automatic matches, historical snapshots, or sends notifications.
            </p>
          </div>
          <Badge tone="neutral">Side-effect-free</Badge>
        </div>

        <div className="jp-analytics__filter-grid" style={{ borderTop: 'none', paddingTop: 0 }}>
          <div className="jp-analytics__field">
            <label htmlFor="ra-resume">Primary analysis resume</label>
            <select id="ra-resume" className="jp-analytics__select" value={selectedId} onChange={(e) => onSelectResume(e.target.value)}>
              {resumes.map((r) => (
                <option key={r.id} value={r.id}>
                  {(r.displayName || r.fileName)}{r.versionNumber ? ` v${r.versionNumber}` : ''}{r.primary ? ' (Primary)' : ''}
                </option>
              ))}
            </select>
          </div>

          <div className="jp-analytics__field">
            <label htmlFor="ra-compare">Compare second version (optional)</label>
            <select id="ra-compare" className="jp-analytics__select" value={compareResumeId} onChange={(e) => setCompareResumeId(e.target.value)}>
              <option value="">Single resume analysis</option>
              {resumes.filter((r) => r.id !== selectedId).map((r) => (
                <option key={r.id} value={r.id}>
                  {(r.displayName || r.fileName)}{r.versionNumber ? ` v${r.versionNumber}` : ''}{r.primary ? ' (Primary)' : ''}
                </option>
              ))}
            </select>
          </div>
        </div>

        <JobPicker
          selectedJobId={selectedJobId}
          onSelect={handleSelectJob}
          pageSize={8}
          label="Search & select target job"
        />

        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
          <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
            {selectedJobLabel ? `Selected: ${selectedJobLabel}` : selectedJobId ? `Selected job ID: ${selectedJobId}` : 'Select an active job above to run analysis.'}
          </span>
          <Button variant="primary" disabled={!selectedJobId || !selectedId || analyzing} onClick={() => void runAnalysis()}>
            {analyzing ? 'Analyzing…' : 'Run Job-Specific Analysis'}
          </Button>
        </div>
      </div>

      {error ? <EmptyState title="Analysis unavailable" description={error} /> : null}

      {result ? (
        <div className={compareResult ? 'jp-analytics__grid-2' : undefined}>
          {[result, ...(compareResult ? [compareResult] : [])].map((res) => (
            <div key={`${res.jobId}-${res.resumeId ?? 'none'}`} className="jp-analytics__panel">
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
                <div>
                  <h4 style={{ margin: 0, fontSize: '1rem' }}>
                    {res.resumeDisplayName ?? 'No resume'}{res.resumeVersionNumber ? ` · v${res.resumeVersionNumber}` : ''}
                  </h4>
                  <p style={{ margin: '4px 0 0', fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                    {res.jobTitle} · {res.companyName} · {res.confidenceLevel} confidence
                  </p>
                </div>
                <MatchRing score={Math.round(res.matchScore)} size={68} />
              </div>

              <p style={{ margin: 0, fontSize: '0.82rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
                {res.explanation.summary}
              </p>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
                <div className="jp-analytics__compare-card">
                  <strong style={{ fontSize: '0.78rem', color: '#30D158' }}>Matched Required ({res.skills.matchedRequired.length})</strong>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4 }}>
                    {res.skills.matchedRequired.length ? res.skills.matchedRequired.map((s) => (
                      <span key={s} className="jp-analytics__chip">{s}</span>
                    )) : <span style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>None detected</span>}
                  </div>
                </div>
                <div className="jp-analytics__compare-card">
                  <strong style={{ fontSize: '0.78rem', color: '#FF453A' }}>Missing Required ({res.skills.missingRequired.length})</strong>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4 }}>
                    {res.skills.missingRequired.length ? res.skills.missingRequired.map((s) => (
                      <span key={s} className="jp-analytics__chip">{s}</span>
                    )) : <span style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>No gaps detected</span>}
                  </div>
                </div>
              </div>
            </div>
          ))}
        </div>
      ) : null}

      {versionDiff ? (
        <div className="jp-analytics__methodology">
          <strong>Version Comparison Difference:</strong> {versionDiff.note}
          {' '}({result?.algorithmVersion})
        </div>
      ) : null}
    </div>
  );
}

export function SkillEvidencePanel({
  parsed,
  onNotify,
}: {
  parsed: ResumeParseResponse | null | undefined;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const { user } = useAuth();
  const [profileSkills, setProfileSkills] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [adding, setAdding] = useState(false);

  // Explicit confirmation modal state (never assumes proficiency from keyword detection)
  const [confirmSkill, setConfirmSkill] = useState<{ name: string; excerpts: string[] } | null>(null);
  const [category, setCategory] = useState<SkillCategory>('TECHNICAL');
  const [proficiency, setProficiency] = useState<SkillProficiencyLevel>('BEGINNER');
  const [isPrimarySkill, setIsPrimarySkill] = useState(false);

  useEffect(() => {
    let active = true;
    setLoading(true);
    skillsApi
      .list()
      .then((list) => {
        if (!active) return;
        setProfileSkills(list.map((s) => s.skillName));
      })
      .catch(() => {
        if (active) setProfileSkills([]);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [user?.id]);

  const rows = useMemo(
    () => compareProfileResumeAndJobSkills(profileSkills, parsed),
    [profileSkills, parsed]
  );

  const openConfirmModal = (name: string, excerpts: string[]) => {
    setCategory('TECHNICAL');
    setProficiency('BEGINNER');
    setIsPrimarySkill(false);
    setConfirmSkill({ name, excerpts });
  };

  const confirmAddSkill = async () => {
    if (!confirmSkill || adding) return;
    setAdding(true);
    try {
      await skillsApi.add({
        skillName: confirmSkill.name,
        category,
        proficiencyLevel: proficiency,
        primary: isPrimarySkill,
      });
      setProfileSkills((prev) =>
        prev.some((p) => p.toLowerCase() === confirmSkill.name.toLowerCase())
          ? prev
          : [...prev, confirmSkill.name]
      );
      onNotify(`Added "${confirmSkill.name}" (${proficiency}) to your profile.`, 'positive');
      setConfirmSkill(null);
    } catch (err) {
      onNotify(err instanceof Error ? err.message : 'Unable to add skill.', 'negative');
    } finally {
      setAdding(false);
    }
  };

  if (loading) {
    return <div className="jp-analytics__skeleton" style={{ height: 180 }} />;
  }

  return (
    <div className="jp-analytics__panel">
      <div className="jp-analytics__panel-head">
        <div>
          <h3 className="jp-analytics__panel-title">Profile vs Resume Skill Evidence</h3>
          <p className="jp-analytics__panel-desc">
            Compares saved profile skills against extracted resume skills and contextual project/experience evidence.
            Adding a skill always requires explicit confirmation of your actual proficiency.
          </p>
        </div>
      </div>

      {rows.length === 0 ? (
        <EmptyState title="No skill evidence available" description="Parse this resume or add skills to your profile to compare coverage." />
      ) : (
        <div className="jp-analytics__table-wrap">
          <table className="jp-analytics__table">
            <thead>
              <tr>
                <th>Skill</th>
                <th>Profile</th>
                <th>Resume</th>
                <th>Contextual Evidence</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.key}>
                  <td style={{ fontWeight: 500 }}>
                    {row.skillName}
                    {row.excerpts.map((ex, i) => (
                      <div key={i} style={{ fontSize: '0.72rem', color: 'var(--text-muted)', marginTop: 3 }}>
                        {ex}
                      </div>
                    ))}
                  </td>
                  <td>{row.inProfile ? <Badge tone="positive">Present</Badge> : <Badge tone="neutral">Not listed</Badge>}</td>
                  <td>{row.inResume ? <Badge tone="positive">Extracted</Badge> : <Badge tone="warning">Not detected</Badge>}</td>
                  <td>
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4 }}>
                      {row.evidenceLevels.map((lvl) => (
                        <span key={lvl} className="jp-analytics__chip">{evidenceBadgeLabel(lvl)}</span>
                      ))}
                    </div>
                  </td>
                  <td>
                    {!row.inProfile && row.inResume ? (
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => openConfirmModal(row.skillName, row.excerpts)}
                      >
                        Add to Profile
                      </Button>
                    ) : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <Modal
        open={Boolean(confirmSkill)}
        onClose={() => { if (!adding) setConfirmSkill(null); }}
        title={`Add "${confirmSkill?.name ?? ''}" to your profile`}
        description="Choose your actual category and proficiency level. Resume keyword detection never assumes proficiency."
        footer={
          <div style={{ display: 'flex', gap: 8 }}>
            <Button variant="secondary" disabled={adding} onClick={() => setConfirmSkill(null)}>Cancel</Button>
            <Button variant="primary" loading={adding} onClick={() => void confirmAddSkill()}>Confirm & Add</Button>
          </div>
        }
      >
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          {confirmSkill?.excerpts.length ? (
            <div className="jp-analytics__methodology">
              {confirmSkill.excerpts.map((ex, idx) => (
                <div key={idx}>{ex}</div>
              ))}
            </div>
          ) : null}

          <div className="jp-analytics__field">
            <label htmlFor="sk-cat">Category</label>
            <select id="sk-cat" className="jp-analytics__select" value={category} onChange={(e) => setCategory(e.target.value as SkillCategory)}>
              <option value="TECHNICAL">Technical</option>
              <option value="TOOL">Tool</option>
              <option value="DOMAIN">Domain</option>
              <option value="NON_TECHNICAL">Non-technical</option>
            </select>
          </div>

          <div className="jp-analytics__field">
            <label htmlFor="sk-prof">Proficiency level</label>
            <select id="sk-prof" className="jp-analytics__select" value={proficiency} onChange={(e) => setProficiency(e.target.value as SkillProficiencyLevel)}>
              <option value="BEGINNER">Beginner</option>
              <option value="INTERMEDIATE">Intermediate</option>
              <option value="ADVANCED">Advanced</option>
              <option value="EXPERT">Expert</option>
            </select>
          </div>

          <label style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
            <input
              type="checkbox"
              checked={isPrimarySkill}
              onChange={(e) => setIsPrimarySkill(e.target.checked)}
            />
            Mark as a primary skill
          </label>
        </div>
      </Modal>
    </div>
  );
}

export function BulletCoachPanel({
  parsed,
  onNotify,
}: {
  parsed: ResumeParseResponse | null | undefined;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const findings = useMemo(() => analyzeBulletStatements(parsed), [parsed]);

  const copyText = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      onNotify('Copied template structure.', 'positive');
    } catch {
      onNotify('Copy unavailable in this browser context.', 'warning');
    }
  };

  return (
    <div className="jp-analytics__panel">
      <div className="jp-analytics__panel-head">
        <div>
          <h3 className="jp-analytics__panel-title">Bullet-Level Resume Coach</h3>
          <p className="jp-analytics__panel-desc">
            Deterministic guidance grounded in your extracted project and experience descriptions. Never fabricates numbers,
            users, or achievements, and never modifies your uploaded document.
          </p>
        </div>
      </div>

      {findings.length === 0 ? (
        <EmptyState
          title="No bullet-level issues flagged"
          description={parsed?.parseStatus === 'PARSED'
            ? 'Your parsed project and experience statements start with clear action verbs and concise structure.'
            : 'Parse this resume first to inspect project and experience bullet statements.'}
        />
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          {findings.map((f) => (
            <div key={f.id} className="jp-analytics__compare-card">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
                <strong>{f.section}: {f.contextTitle}</strong>
                <Badge tone="warning">{f.issue}</Badge>
              </div>
              <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', fontStyle: 'italic' }}>
                “{f.originalStatement}”
              </div>
              <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
                {f.recommendedImprovement}
              </p>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
                <code style={{ fontSize: '0.75rem', color: '#6ab6ff' }}>{f.suggestedStructure}</code>
                <Button variant="ghost" size="sm" onClick={() => void copyText(f.suggestedStructure)}>
                  Copy structure
                </Button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
