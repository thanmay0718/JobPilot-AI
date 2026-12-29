import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type {
  FindMyMatchesSummaryResponse,
  JobMatchItem,
  MatchReadinessResponse,
  PublicJobDetailItem,
  ResumeResponse,
} from '../../api/models';
import { jobsApi, matchesApi, resumeApi } from '../../api/services';
import { useSavedJobs } from '../../state/SavedJobsContext';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, CloseIcon, SearchIcon } from '../../components/ui/Icons';
import { MatchRing } from '../../components/ui/MatchRing';
import { MatchScoreSlider } from '../../components/ui/MatchScoreSlider';
import { Badge, EmptyState, ErrorState, Pagination, SegmentedControl, Skeleton } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';

type SortOption = 'score_desc' | 'posted_desc' | 'matched_desc' | 'company_asc';
type ScopeTab = 'qualified' | 'all' | 'below' | 'saved';

function formatScore(score: number): string {
  const num = Number(score);
  if (Number.isNaN(num)) return '—';
  return Number.isInteger(num) ? `${num}%` : `${num.toFixed(1)}%`;
}

function getScoreLabel(score: number, qualificationStatus: string): string {
  if (qualificationStatus !== 'QUALIFIED') return 'Needs review';
  if (score >= 85) return 'Strong match';
  if (score >= 70) return 'Good match';
  return 'Fair match';
}

function getCompanyInitials(name?: string): string {
  if (!name) return 'JP';
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0]!.slice(0, 2).toUpperCase();
  return `${parts[0]![0] ?? ''}${parts[1]![0] ?? ''}`.toUpperCase();
}

function formatExperience(min?: number | null, max?: number | null): string | null {
  if (min == null && max == null) return null;
  if (min != null && max != null) return `${min}–${max} yrs`;
  if (min != null) return `${min}+ yrs`;
  return `Up to ${max} yrs`;
}

function formatSalary(min?: number | null, max?: number | null, currency?: string | null): string | null {
  if (min == null && max == null) return null;
  const cur = (currency || 'INR').trim();
  const fmt = (v: number) => {
    try {
      return new Intl.NumberFormat('en-IN', { style: 'currency', currency: cur, maximumFractionDigits: 0 }).format(v);
    } catch {
      return `${cur} ${v.toLocaleString()}`;
    }
  };
  if (min != null && max != null) return `${fmt(min)} – ${fmt(max)}`;
  if (min != null) return `${fmt(min)}+`;
  return `Up to ${fmt(max!)}`;
}

function formatRelativeDate(iso?: string | null, fallbackIso?: string | null): string {
  const value = iso || fallbackIso;
  if (!value) return '';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return '';
  const diffHours = Math.max(0, Math.floor((Date.now() - d.getTime()) / 3_600_000));
  if (diffHours < 1) return 'Just now';
  if (diffHours < 24) return `${diffHours}h ago`;
  const days = Math.floor(diffHours / 24);
  if (days < 30) return `${days}d ago`;
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
}

function formatTimestamp(iso?: string | null): string {
  if (!iso) return 'Unknown';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return 'Unknown';
  return d.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

function isSafeExternalUrl(url?: string | null): boolean {
  if (!url) return false;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' || u.protocol === 'http:';
  } catch {
    return false;
  }
}

function formatFitLabel(fit?: string | null): { text: string; tone: 'positive' | 'warning' | 'neutral' | 'negative' } {
  switch ((fit || 'UNKNOWN').toUpperCase()) {
    case 'MATCH':
    case 'STRONG':
    case 'EXACT':
    case 'COMPATIBLE':
    case 'ELIGIBLE':
      return { text: 'Compatible', tone: 'positive' };
    case 'PARTIAL':
    case 'FLEXIBLE':
    case 'STRETCH':
      return { text: 'Partial fit', tone: 'warning' };
    case 'MISMATCH':
    case 'INCOMPATIBLE':
    case 'OVERQUALIFIED':
    case 'UNDERQUALIFIED':
      return { text: 'Not aligned', tone: 'negative' };
    default:
      return { text: 'Not specified', tone: 'neutral' };
  }
}

function formatFactorName(factor: string): string {
  switch (factor.toUpperCase()) {
    case 'SKILLS':
      return 'Technical Skills';
    case 'ROLE':
      return 'Role Alignment';
    case 'EXPERIENCE':
      return 'Experience Fit';
    case 'LOCATION_WORK_MODE':
      return 'Location & Work Mode';
    default:
      return factor.replace(/_/g, ' ');
  }
}

function confidenceTone(level?: string): 'positive' | 'warning' | 'neutral' {
  switch ((level || '').toUpperCase()) {
    case 'HIGH':
      return 'positive';
    case 'MEDIUM':
      return 'warning';
    default:
      return 'neutral';
  }
}

export function RecommendedJobsPage({
  onNavigateOnboarding,
  onNavigateDiscover,
  onAnalyzeJob,
  onNavigateApplications,
  onNotify,
}: {
  onNavigateOnboarding: (path: string) => void;
  onNavigateDiscover: () => void;
  onAnalyzeJob?: (jobId: string) => void;
  onNavigateApplications?: () => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const [scope, setScope] = useState<ScopeTab>('qualified');
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [locationFilter, setLocationFilter] = useState('');
  const [workMode, setWorkMode] = useState('');
  const [employmentType, setEmploymentType] = useState('');
  const [confidenceLevel, setConfidenceLevel] = useState('');
  const [postedWindow, setPostedWindow] = useState('');
  const [savedOnly, setSavedOnly] = useState(false);
  const [minScore, setMinScore] = useState<number>(0);
  const [sortBy, setSortBy] = useState<SortOption>('score_desc');
  const [showFilters, setShowFilters] = useState(false);
  const [page, setPage] = useState(0);

  const [matches, setMatches] = useState<JobMatchItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const { savedIds, busyIds, syncStatusForJobIds, toggleSave } = useSavedJobs();

  const [primaryResume, setPrimaryResume] = useState<ResumeResponse | null | undefined>(undefined);
  const [resumeLoadError, setResumeLoadError] = useState<string | null>(null);
  const [readiness, setReadiness] = useState<MatchReadinessResponse | null>(null);
  const [findingMatches, setFindingMatches] = useState(false);
  const [findSummary, setFindSummary] = useState<FindMyMatchesSummaryResponse | null>(null);
  const [retryingParse, setRetryingParse] = useState(false);

  const [selectedMatch, setSelectedMatch] = useState<JobMatchItem | null>(null);
  const [selectedDetail, setSelectedDetail] = useState<PublicJobDetailItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [rescoringId, setRescoringId] = useState<string | null>(null);

  const reqSeq = useRef(0);
  const detailSeq = useRef(0);
  const findingRef = useRef(false);

  // Debounce search query (300ms)
  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(t);
  }, [query]);

  const loadReadiness = useCallback(async () => {
    try {
      const snap = await matchesApi.readiness();
      setReadiness(snap);
    } catch {
      // Keep prior readiness if unavailable; main list error banner handles API failures.
    }
  }, []);

  const loadPrimaryResume = useCallback(async () => {
    setResumeLoadError(null);
    try {
      const list = await resumeApi.list();
      // Never select an arbitrary first resume when no primary resume is designated.
      const primary = list.find((r) => r.primary) ?? null;
      setPrimaryResume(primary);
    } catch (err) {
      setPrimaryResume(undefined);
      setResumeLoadError(err instanceof ApiError ? err.message : 'Unable to verify your primary resume right now.');
    }
  }, []);

  // Load actual primary resume & authoritative readiness once. Saved status uses shared SavedJobsContext.
  useEffect(() => {
    void loadPrimaryResume();
    void loadReadiness();
  }, [loadPrimaryResume, loadReadiness]);

  // Hydrate saved status strictly for currently visible matches (bounded bulk lookup).
  useEffect(() => {
    if (matches.length > 0) {
      void syncStatusForJobIds(matches.map((m) => m.jobId));
    }
  }, [matches, syncStatusForJobIds]);

  // Escape key closes detail view
  useEffect(() => {
    if (!selectedMatch) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setSelectedMatch(null);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [selectedMatch]);

  const loadMatches = useCallback(async () => {
    const seq = ++reqSeq.current;
    setLoading(true);
    setError(null);
    try {
      const postedAfter = postedWindow
        ? new Date(Date.now() - Number(postedWindow) * 86_400_000).toISOString()
        : undefined;
      const res = await matchesApi.search({
        q: debouncedQuery,
        location: locationFilter,
        workMode: workMode || undefined,
        employmentType: employmentType || undefined,
        confidenceLevel: confidenceLevel || undefined,
        minScore,
        qualifiedOnly: scope === 'qualified',
        belowThresholdOnly: scope === 'below',
        savedOnly: scope === 'saved' || savedOnly,
        postedAfter,
        sortBy,
        page,
        size: 12,
      });
      if (seq !== reqSeq.current) return;
      setMatches(res.content ?? []);
      setTotalElements(res.totalElements ?? 0);
      setTotalPages(Math.max(1, res.totalPages ?? 1));
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load recommended jobs right now.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [scope, debouncedQuery, locationFilter, workMode, employmentType, confidenceLevel, minScore, savedOnly, postedWindow, sortBy, page]);

  useEffect(() => {
    loadMatches();
  }, [loadMatches]);

  const handleSelectMatch = async (match: JobMatchItem) => {
    setSelectedMatch(match);
    setSelectedDetail(null);
    const seq = ++detailSeq.current;
    setDetailLoading(true);
    try {
      const detail = await jobsApi.getById(match.jobId);
      if (seq === detailSeq.current) setSelectedDetail(detail);
    } catch {
      // Fall back gracefully to match summary metadata
    } finally {
      if (seq === detailSeq.current) setDetailLoading(false);
    }
  };

  const handleToggleSave = async (jobId: string) => {
    const res = await toggleSave(jobId);
    if (res.ok) {
      onNotify(res.saved ? 'Saved to your list.' : 'Removed from saved jobs.', res.saved ? 'positive' : 'default');
      if (!res.saved && savedOnly) loadMatches();
    } else if (res.error) {
      onNotify(res.error, 'negative');
    }
  };

  const handleRescore = async (match: JobMatchItem) => {
    if (rescoringId) return;
    setRescoringId(match.jobId);
    try {
      const updated = await matchesApi.rescoreJob(match.jobId, match.resumeId ?? primaryResume?.id ?? null);
      setMatches((prev) => prev.map((m) => (m.jobId === match.jobId ? updated : m)));
      if (selectedMatch?.jobId === match.jobId) setSelectedMatch(updated);
      onNotify('Match refreshed with your latest resume and job data.', 'positive');
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to refresh match right now.', 'warning');
    } finally {
      setRescoringId(null);
    }
  };

  const handleFindMyMatches = async () => {
    if (findingRef.current) return;
    findingRef.current = true;
    setFindingMatches(true);
    setFindSummary(null);
    try {
      const summary = await matchesApi.findMyMatches();
      setFindSummary(summary);
      onNotify(
        summary.evaluated > 0
          ? `Evaluated ${summary.evaluated} opening${summary.evaluated === 1 ? '' : 's'}. Found ${summary.qualified} qualified match${summary.qualified === 1 ? '' : 'es'}.`
          : summary.alreadyCurrent > 0
            ? `All ${summary.alreadyCurrent} eligible openings are already up to date.`
            : 'No new openings were evaluated.',
        summary.failed > 0 ? 'warning' : 'positive'
      );
      await Promise.all([loadReadiness(), loadMatches()]);
    } catch (err) {
      onNotify(
        err instanceof ApiError ? err.message : 'Matching could not be completed right now. Please try again.',
        'warning'
      );
      await loadReadiness();
    } finally {
      findingRef.current = false;
      setFindingMatches(false);
    }
  };

  const handleRetryParse = async () => {
    if (!primaryResume || retryingParse) return;
    setRetryingParse(true);
    try {
      const res = await resumeApi.parse(primaryResume.id);
      setPrimaryResume((prev) => (prev ? { ...prev, parseStatus: res.parseStatus, parsedAt: res.parsedAt } : prev));
      if (res.parseStatus === 'PARSED') {
        onNotify('Resume parsed successfully. Refreshing recommendations.', 'positive');
        await Promise.all([loadReadiness(), loadMatches()]);
      } else {
        onNotify(res.errorSummary || 'Resume processing is temporarily unavailable. Please try again shortly.', 'warning');
      }
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Resume processing is temporarily unavailable.', 'warning');
    } finally {
      setRetryingParse(false);
    }
  };

  const clearFilters = () => {
    setQuery('');
    setDebouncedQuery('');
    setLocationFilter('');
    setWorkMode('');
    setEmploymentType('');
    setConfidenceLevel('');
    setPostedWindow('');
    setSavedOnly(false);
    setMinScore(0);
    setSortBy('score_desc');
    setPage(0);
  };

  const hasActiveFilters = Boolean(
    query || locationFilter || workMode || employmentType || confidenceLevel || postedWindow || savedOnly || minScore > 0
  );
  const activeFilterCount =
    [locationFilter, workMode, employmentType, confidenceLevel, postedWindow].filter(Boolean).length +
    (savedOnly ? 1 : 0) +
    (minScore > 0 ? 1 : 0);

  return (
    <div className="jp-reveal">
      {/* Header */}
      <div className="jp-hero-row" style={{ marginBottom: 20, gap: 16 }}>
        <div>
          <h2 className="jp-page-title">Recommended Jobs</h2>
          <p className="jp-page-subtitle">
            Personalized opportunities ranked by explainable AI matching against your parsed resume and preferences.
          </p>
        </div>
        <div className="jp-row" style={{ gap: 10, flexWrap: 'wrap' }}>
          <SegmentedControl
            label="Recommendation scope"
            value={scope}
            onChange={(next) => {
              setScope(next);
              setPage(0);
            }}
            options={[
              { value: 'qualified', label: 'Qualified Matches' },
              { value: 'all', label: 'All Evaluated' },
              { value: 'below', label: 'Below Threshold' },
              { value: 'saved', label: 'Saved Matches' },
            ]}
          />
          <Button
            variant="primary"
            size="sm"
            loading={findingMatches}
            disabled={findingMatches}
            onClick={handleFindMyMatches}
          >
            Find My Matches
          </Button>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => {
              void loadReadiness();
              void loadMatches();
            }}
            disabled={loading}
          >
            Refresh
          </Button>
        </div>
      </div>

      {/* Completion summary from manual Find My Matches */}
      {findSummary ? (
        <div
          className="jp-card"
          style={{
            padding: '14px 18px',
            marginBottom: 16,
            borderColor: findSummary.failed > 0 ? 'rgba(255, 159, 10, 0.35)' : 'rgba(48, 209, 88, 0.3)',
          }}
        >
          <div className="jp-row-between" style={{ gap: 12, flexWrap: 'wrap' }}>
            <div className="jp-row" style={{ gap: 14, flexWrap: 'wrap', fontSize: 'var(--text-support)' }}>
              <span className="jp-tabular">Jobs evaluated: <strong>{findSummary.evaluated}</strong></span>
              <span className="jp-tabular">Qualified matches: <strong>{findSummary.qualified}</strong></span>
              <span className="jp-tabular">Below threshold: <strong>{findSummary.belowThreshold}</strong></span>
              <span className="jp-tabular">Ineligible jobs: <strong>{findSummary.ineligible}</strong></span>
              <span className="jp-tabular">Already current: <strong>{findSummary.alreadyCurrent}</strong></span>
              <span className="jp-tabular">Failed evaluations: <strong>{findSummary.failed}</strong></span>
            </div>
            <Button variant="ghost" size="sm" onClick={() => setFindSummary(null)}>
              Dismiss
            </Button>
          </div>
        </div>
      ) : null}

      {/* Resume Readiness Banner */}
      {resumeLoadError ? (
        <div className="jp-card" style={{ padding: '16px 20px', marginBottom: 18, borderColor: 'rgba(255, 69, 58, 0.35)' }}>
          <div className="jp-row-between" style={{ gap: 14, flexWrap: 'wrap' }}>
            <div>
              <p style={{ fontWeight: 600, color: 'var(--text-primary)' }}>Could not verify your primary resume</p>
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', marginTop: 2 }}>
                {resumeLoadError}
              </p>
            </div>
            <Button variant="secondary" size="sm" onClick={loadPrimaryResume}>
              Retry
            </Button>
          </div>
        </div>
      ) : primaryResume === null ? (
        <div className="jp-card" style={{ padding: '16px 20px', marginBottom: 18, borderColor: 'rgba(255, 159, 10, 0.35)' }}>
          <div className="jp-row-between" style={{ gap: 14, flexWrap: 'wrap' }}>
            <div>
              <p style={{ fontWeight: 600, color: 'var(--text-primary)' }}>No primary resume selected</p>
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', marginTop: 2 }}>
                Upload or select your primary resume to receive personalized recommendations.
              </p>
            </div>
            <Button variant="primary" size="sm" onClick={() => onNavigateOnboarding('/resumes')}>
              Select primary resume
            </Button>
          </div>
        </div>
      ) : primaryResume?.parseStatus === 'FAILED' ? (
        <div className="jp-card" style={{ padding: '16px 20px', marginBottom: 18, borderColor: 'rgba(255, 69, 58, 0.35)' }}>
          <div className="jp-row-between" style={{ gap: 14, flexWrap: 'wrap' }}>
            <div>
              <p style={{ fontWeight: 600, color: 'var(--text-primary)' }}>Resume parsing needs attention</p>
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', marginTop: 2 }}>
                Your file ({primaryResume.fileName}) is safely stored. Retry parsing or replace it with a text-based PDF or DOCX.
              </p>
            </div>
            <div className="jp-row" style={{ gap: 8 }}>
              <Button variant="primary" size="sm" loading={retryingParse} onClick={handleRetryParse}>
                Retry parsing
              </Button>
              <Button variant="secondary" size="sm" onClick={() => onNavigateOnboarding('/onboarding/resume')}>
                Manage resume
              </Button>
            </div>
          </div>
        </div>
      ) : primaryResume?.parseStatus === 'PARSED' ? (
        <div className="jp-row-between" style={{ marginBottom: 16, padding: '10px 14px', borderRadius: 'var(--radius-md)', background: 'rgba(48, 209, 88, 0.06)', border: '1px solid rgba(48, 209, 88, 0.2)', gap: 12, flexWrap: 'wrap' }}>
          <div className="jp-row" style={{ gap: 8, fontSize: 'var(--text-support)' }}>
            <Badge tone="positive">Resume ready</Badge>
            <span style={{ color: 'var(--text-secondary)' }}>
              Matching against <strong style={{ color: 'var(--text-primary)' }}>{primaryResume.fileName}</strong>
            </span>
          </div>
          <Button variant="ghost" size="sm" onClick={() => onNavigateOnboarding('/onboarding/resume')}>
            Review resume
          </Button>
        </div>
      ) : null}

      {/* Search, Sort & Filters */}
      <div className="jp-card" style={{ padding: 16, marginBottom: 20 }}>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <div className="jp-input-wrap" style={{ flex: '1 1 260px' }}>
            <span className="jp-input-icon"><SearchIcon size={15} /></span>
            <input
              className="jp-input jp-input--with-icon"
              placeholder="Search by job title or company"
              aria-label="Search recommended jobs"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>

          <select
            className="jp-select"
            style={{ width: 195 }}
            aria-label="Sort recommendations"
            value={sortBy}
            onChange={(e) => {
              setSortBy(e.target.value as SortOption);
              setPage(0);
            }}
          >
            <option value="score_desc">Highest match first</option>
            <option value="posted_desc">Most recently posted</option>
            <option value="matched_desc">Recently matched</option>
            <option value="company_asc">Company name (A–Z)</option>
          </select>

          <Button variant="secondary" size="md" onClick={() => setShowFilters((v) => !v)}>
            Filters{activeFilterCount > 0 ? ` (${activeFilterCount})` : ''}
          </Button>
          {hasActiveFilters ? (
            <Button variant="ghost" size="sm" onClick={clearFilters}>
              Clear filters
            </Button>
          ) : null}
        </div>

        {showFilters ? (
          <div style={{ marginTop: 16, paddingTop: 16, borderTop: '1px solid var(--border-subtle)' }}>
            <div className="jp-form-grid-2" style={{ gap: 12 }}>
              <div className="jp-field">
                <label htmlFor="rec-loc" className="jp-field__label">Location</label>
                <input
                  id="rec-loc"
                  className="jp-input"
                  placeholder="e.g. Bengaluru, Hyderabad, Remote"
                  value={locationFilter}
                  onChange={(e) => {
                    setLocationFilter(e.target.value);
                    setPage(0);
                  }}
                />
              </div>

              <div className="jp-field">
                <label htmlFor="rec-mode" className="jp-field__label">Work mode</label>
                <select
                  id="rec-mode"
                  className="jp-select"
                  value={workMode}
                  onChange={(e) => {
                    setWorkMode(e.target.value);
                    setPage(0);
                  }}
                >
                  <option value="">Any work mode</option>
                  <option value="REMOTE">Remote</option>
                  <option value="HYBRID">Hybrid</option>
                  <option value="ONSITE">On-site</option>
                </select>
              </div>

              <div className="jp-field">
                <label htmlFor="rec-type" className="jp-field__label">Employment type</label>
                <select
                  id="rec-type"
                  className="jp-select"
                  value={employmentType}
                  onChange={(e) => {
                    setEmploymentType(e.target.value);
                    setPage(0);
                  }}
                >
                  <option value="">Any type</option>
                  <option value="FULL_TIME">Full-time</option>
                  <option value="INTERNSHIP">Internship</option>
                  <option value="PART_TIME">Part-time</option>
                  <option value="CONTRACT">Contract</option>
                </select>
              </div>

              <div className="jp-field">
                <label htmlFor="rec-conf" className="jp-field__label">Confidence level</label>
                <select
                  id="rec-conf"
                  className="jp-select"
                  value={confidenceLevel}
                  onChange={(e) => {
                    setConfidenceLevel(e.target.value);
                    setPage(0);
                  }}
                >
                  <option value="">Any confidence</option>
                  <option value="HIGH">High confidence</option>
                  <option value="MEDIUM">Medium confidence</option>
                  <option value="LOW">Low confidence</option>
                </select>
              </div>

              <div className="jp-field">
                <label htmlFor="rec-date" className="jp-field__label">Posted date</label>
                <select
                  id="rec-date"
                  className="jp-select"
                  value={postedWindow}
                  onChange={(e) => {
                    setPostedWindow(e.target.value);
                    setPage(0);
                  }}
                >
                  <option value="">Any time</option>
                  <option value="1">Last 24 hours</option>
                  <option value="3">Last 3 days</option>
                  <option value="7">Last 7 days</option>
                  <option value="14">Last 14 days</option>
                  <option value="30">Last 30 days</option>
                </select>
              </div>

              <div className="jp-field" style={{ justifyContent: 'flex-end' }}>
                <label className="jp-check">
                  <input
                    type="checkbox"
                    checked={savedOnly}
                    onChange={(e) => {
                      setSavedOnly(e.target.checked);
                      setPage(0);
                    }}
                  />
                  <span>Saved jobs only</span>
                </label>
              </div>
            </div>

            <div style={{ marginTop: 16 }}>
              <MatchScoreSlider
                value={minScore}
                onChange={(val) => {
                  setMinScore(val);
                  setPage(0);
                }}
              />
            </div>
          </div>
        ) : null}
      </div>

      {/* Results count */}
      <div className="jp-row-between" style={{ marginBottom: 14, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
        <span className="jp-tabular">
          {totalElements === 0 && loading
            ? 'Loading recommendations…'
            : `${totalElements} ${
                scope === 'qualified'
                  ? 'qualified'
                  : scope === 'below'
                    ? 'below-threshold'
                    : scope === 'saved'
                      ? 'saved'
                      : 'evaluated'
              } match${totalElements === 1 ? '' : 'es'}`}
        </span>
      </div>

      {/* Main Layout: Responsive Split View on Desktop */}
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: selectedMatch ? 'minmax(0, 1.12fr) minmax(0, 0.88fr)' : '1fr',
          gap: 20,
          alignItems: 'start',
        }}
      >
        <div className="jp-stack" style={{ gap: 14 }}>
          {error ? (
            <ErrorState title="Recommendations could not be loaded." description={error} onRetry={loadMatches} />
          ) : loading ? (
            [0, 1, 2, 3].map((i) => (
              <div key={i} className="jp-card jp-stack">
                <div className="jp-row-between">
                  <div style={{ width: '65%' }} className="jp-stack">
                    <Skeleton width="70%" height={18} />
                    <Skeleton width="42%" height={13} />
                  </div>
                  <Skeleton width={64} height={64} />
                </div>
                <Skeleton width="85%" height={14} />
              </div>
            ))
          ) : matches.length === 0 ? (
            hasActiveFilters ? (
              <EmptyState
                title="No recommendations match your selected filters."
                description="Try lowering the minimum match score or clearing location and work mode filters."
                actionLabel="Clear filters"
                onAction={clearFilters}
              />
            ) : readiness?.state === 'NO_ACTIVE_JOBS' ? (
              <EmptyState
                title="No active openings have been collected yet."
                description="Once job openings are discovered from approved sources, you can evaluate them here."
                actionLabel="Discover jobs"
                onAction={onNavigateDiscover}
              />
            ) : readiness?.state === 'NO_PRIMARY_RESUME' ? (
              <EmptyState
                title="Upload or select your primary resume to receive personalized recommendations."
                description="JobPilot AI never guesses your resume. Choose your primary parsed PDF or DOCX to get started."
                actionLabel="Select primary resume"
                onAction={() => onNavigateOnboarding('/resumes')}
              />
            ) : readiness?.state === 'RESUME_PARSING_FAILED' ? (
              <EmptyState
                title="Your resume could not be analyzed. Retry parsing to continue."
                description="Your file is safely stored. Retry parsing or replace it with a text-based PDF or DOCX."
                actionLabel="Retry parsing"
                onAction={handleRetryParse}
              />
            ) : readiness?.state === 'RESUME_NOT_PARSED' ? (
              <EmptyState
                title="Your primary resume has not been parsed yet."
                description="Parse your primary resume so JobPilot AI can extract your skills and compute accurate scores."
                actionLabel="Manage resume"
                onAction={() => onNavigateOnboarding('/resumes')}
              />
            ) : readiness?.state === 'AI_SERVICE_UNAVAILABLE' ? (
              <EmptyState
                title="Resume matching is temporarily unavailable. Try again later."
                description="The matching service could not be reached right now."
                actionLabel="Refresh recommendations"
                onAction={() => {
                  void loadReadiness();
                  void loadMatches();
                }}
              />
            ) : readiness?.state === 'MATCHING_IN_PROGRESS' || findingMatches ? (
              <EmptyState
                title="Analyzing your resume against available opportunities."
                description="Evaluating eligible active openings against your parsed primary resume."
                actionLabel="Refresh recommendations"
                onAction={loadMatches}
              />
            ) : readiness?.state === 'MATCHING_NOT_STARTED' ? (
              <EmptyState
                title="Active jobs are available but have not yet been evaluated against your resume."
                description={`Found ${readiness.activeJobsCount} active openings (${readiness.eligibleJobsCount} eligible). Run matching to generate personalized recommendations.`}
                actionLabel="Find My Matches"
                onAction={handleFindMyMatches}
              />
            ) : scope === 'qualified' && (readiness?.belowThresholdMatchesCount ?? 0) > 0 ? (
              <EmptyState
                title="Your jobs have been evaluated, but none meet your current minimum match score."
                description={`View all evaluated results or review your job preferences (current threshold: ${readiness?.minMatchScoreThreshold ?? 60}%).`}
                actionLabel="View all evaluated jobs"
                onAction={() => {
                  setScope('all');
                  setPage(0);
                }}
              />
            ) : scope === 'saved' ? (
              <EmptyState
                title="No saved matches yet."
                description="Save any evaluated recommendation to keep track of it here."
                actionLabel="View all evaluated jobs"
                onAction={() => {
                  setScope('all');
                  setPage(0);
                }}
              />
            ) : (
              <EmptyState
                title="No evaluated matches yet."
                description="Click Find My Matches to evaluate active opportunities against your parsed primary resume."
                actionLabel="Find My Matches"
                onAction={handleFindMyMatches}
              />
            )
          ) : (
            matches.map((match) => {
              const isSelected = selectedMatch?.id === match.id;
              const isSaved = savedIds.has(match.jobId);
              const expText = formatExperience(match.experienceMinYears, match.experienceMaxYears);
              const salaryText = formatSalary(match.salaryMin, match.salaryMax, match.salaryCurrency);
              const dateText = formatRelativeDate(match.postedAt, match.firstSeenAt);
              const matchedSkills = [
                ...(match.skills?.matchedRequired ?? []),
                ...(match.skills?.matchedPreferred ?? []),
              ];
              const missingRequired = match.skills?.missingRequired ?? [];
              const safeUrl = isSafeExternalUrl(match.applicationUrl) ? match.applicationUrl! : null;

              return (
                <TiltCard
                  key={match.id}
                  className={`jp-card jp-card--interactive ${isSelected ? 'jp-card--elevated' : ''}`}
                >
                  <article
                    style={{
                      padding: '20px 22px',
                      borderColor: isSelected ? 'var(--border-focus)' : undefined,
                      cursor: 'pointer',
                    }}
                    role="button"
                    tabIndex={0}
                    aria-label={`View match details for ${match.jobTitle || 'role'} at ${match.companyName || 'company'}, ${formatScore(match.matchScore)} match`}
                    onClick={() => handleSelectMatch(match)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        handleSelectMatch(match);
                      }
                    }}
                  >
                    <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 16 }}>
                      <div className="jp-row" style={{ gap: 14, alignItems: 'flex-start', minWidth: 0 }}>
                        <div
                          aria-hidden="true"
                          style={{
                            width: 44,
                            height: 44,
                            borderRadius: 12,
                            background: 'var(--surface-elevated)',
                            border: '1px solid var(--border-elevated)',
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            fontWeight: 600,
                            fontSize: '0.875rem',
                            color: 'var(--text-primary)',
                            flexShrink: 0,
                          }}
                        >
                          {getCompanyInitials(match.companyName)}
                        </div>
                        <div style={{ minWidth: 0 }}>
                          <h3 style={{ fontSize: 'var(--text-card)', fontWeight: 600, color: 'var(--text-primary)' }}>
                            {match.jobTitle || 'Role'}
                          </h3>
                          <p style={{ marginTop: 2, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                            {match.companyName || 'Employer'}
                            {salaryText ? ` · ${salaryText}` : ''}
                          </p>
                        </div>
                      </div>

                      <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', flexShrink: 0 }}>
                        <MatchRing score={Number(match.matchScore)} size={62} />
                        <span style={{ marginTop: 4, fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                          {getScoreLabel(Number(match.matchScore), match.qualificationStatus)}
                        </span>
                      </div>
                    </div>

                    {/* Metadata Badges */}
                    <div className="jp-row" style={{ marginTop: 12, gap: 6, flexWrap: 'wrap' }}>
                      {match.location ? <Badge tone="neutral">{match.location}</Badge> : null}
                      {match.workMode && match.workMode !== 'UNSPECIFIED' ? (
                        <Badge tone="neutral">{match.workMode}</Badge>
                      ) : null}
                      {match.employmentType && match.employmentType !== 'UNKNOWN' ? (
                        <Badge tone="neutral">{match.employmentType.replace(/_/g, ' ')}</Badge>
                      ) : null}
                      {expText ? <Badge tone="neutral">{expText}</Badge> : null}
                      <Badge tone={confidenceTone(match.confidenceLevel)}>
                        {match.confidenceLevel} confidence
                      </Badge>
                      {match.stale ? <Badge tone="warning">Stale</Badge> : null}
                    </div>

                    {/* Skills Summary */}
                    {matchedSkills.length > 0 || missingRequired.length > 0 ? (
                      <div className="jp-row" style={{ marginTop: 12, gap: 6, flexWrap: 'wrap' }}>
                        {matchedSkills.slice(0, 4).map((sk) => (
                          <Badge key={`m-${sk}`} tone="positive">{sk}</Badge>
                        ))}
                        {missingRequired.slice(0, 2).map((sk) => (
                          <Badge key={`x-${sk}`} tone="warning">Missing: {sk}</Badge>
                        ))}
                      </div>
                    ) : null}

                    {/* Footer Actions */}
                    <div className="jp-row-between" style={{ marginTop: 16, gap: 10, flexWrap: 'wrap' }}>
                      <span style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                        {dateText ? `Posted ${dateText}` : `Matched ${formatRelativeDate(match.generatedAt)}`}
                      </span>
                      <div className="jp-row" style={{ gap: 8 }} onClick={(e) => e.stopPropagation()}>
                        <Button variant="ghost" size="sm" onClick={() => handleSelectMatch(match)}>
                          View details
                        </Button>
                        {onAnalyzeJob ? (
                          <Button variant="ghost" size="sm" onClick={() => onAnalyzeJob(match.jobId)}>
                            Analyze Resume
                          </Button>
                        ) : null}
                        {onNavigateApplications ? (
                          <Button variant="ghost" size="sm" onClick={onNavigateApplications}>
                            Track Application
                          </Button>
                        ) : null}
                        <Button
                          variant={isSaved ? 'accent' : 'secondary'}
                          size="sm"
                          loading={busyIds.has(match.jobId)}
                          onClick={() => handleToggleSave(match.jobId)}
                        >
                          {isSaved ? 'Saved' : 'Save'}
                        </Button>
                        {safeUrl ? (
                          <a
                            href={safeUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="jp-btn jp-btn--primary jp-btn--sm"
                          >
                            Official posting <ArrowUpRightIcon size={13} />
                          </a>
                        ) : null}
                      </div>
                    </div>
                  </article>
                </TiltCard>
              );
            })
          )}

          {!loading && matches.length > 0 ? (
            <div style={{ marginTop: 8 }}>
              <Pagination
                page={page + 1}
                totalPages={totalPages}
                onChange={(p) => setPage(p - 1)}
              />
            </div>
          ) : null}
        </div>

        {/* Explainable Job Details Panel */}
        {selectedMatch ? (
          <aside
            className="jp-card jp-card--elevated"
            style={{ position: 'sticky', top: 84, padding: 24, maxHeight: 'calc(100vh - 108px)', overflowY: 'auto' }}
            aria-label="Job match details"
          >
            <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 12, marginBottom: 18 }}>
              <div style={{ minWidth: 0 }}>
                <h3 style={{ fontSize: '1.2rem', fontWeight: 600, color: 'var(--text-primary)' }}>
                  {selectedMatch.jobTitle || 'Role'}
                </h3>
                <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                  {selectedMatch.companyName || 'Employer'}
                  {selectedMatch.location ? ` · ${selectedMatch.location}` : ''}
                </p>
              </div>
              <Button variant="ghost" size="sm" aria-label="Close job details" onClick={() => setSelectedMatch(null)}>
                <CloseIcon size={16} />
              </Button>
            </div>

            {/* B. Your Match */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 18,
                padding: 16,
                borderRadius: 'var(--radius-md)',
                background: 'var(--bg-secondary)',
                border: '1px solid var(--border-subtle)',
                marginBottom: 18,
              }}
            >
              <MatchRing score={Number(selectedMatch.matchScore)} size={82} />
              <div className="jp-stack" style={{ gap: 6, minWidth: 0 }}>
                <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                  <Badge tone={selectedMatch.qualificationStatus === 'QUALIFIED' ? 'positive' : 'warning'}>
                    {selectedMatch.qualificationStatus === 'QUALIFIED' ? 'Qualified' : 'Not qualified'}
                  </Badge>
                  <Badge tone={confidenceTone(selectedMatch.confidenceLevel)}>
                    {selectedMatch.confidenceLevel} confidence
                  </Badge>
                </div>
                <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  Completeness:{' '}
                  <strong className="jp-tabular" style={{ color: 'var(--text-primary)' }}>
                    {selectedMatch.dataCompletenessScore != null ? `${Math.round(Number(selectedMatch.dataCompletenessScore))}%` : 'Unknown'}
                  </strong>
                  {' · '}Matched {formatTimestamp(selectedMatch.generatedAt)}
                </p>
                {selectedMatch.algorithmVersion ? (
                  <p style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                    Model: {selectedMatch.algorithmVersion}
                  </p>
                ) : null}
              </div>
            </div>

            {/* G. Actions */}
            <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap', marginBottom: 20 }}>
              {isSafeExternalUrl(selectedDetail?.canonicalUrl || selectedMatch.applicationUrl) ? (
                <a
                  href={(selectedDetail?.canonicalUrl || selectedMatch.applicationUrl)!}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="jp-btn jp-btn--primary jp-btn--sm"
                >
                  View official posting <ArrowUpRightIcon size={14} />
                </a>
              ) : null}
              <Button
                variant={savedIds.has(selectedMatch.jobId) ? 'accent' : 'secondary'}
                size="sm"
                loading={busyIds.has(selectedMatch.jobId)}
                onClick={() => handleToggleSave(selectedMatch.jobId)}
              >
                {savedIds.has(selectedMatch.jobId) ? 'Saved' : 'Save job'}
              </Button>
              <Button
                variant="secondary"
                size="sm"
                loading={rescoringId === selectedMatch.jobId}
                onClick={() => handleRescore(selectedMatch)}
              >
                Refresh match
              </Button>
              <Button variant="ghost" size="sm" onClick={() => onNavigateOnboarding('/onboarding/resume')}>
                Review resume
              </Button>
            </div>

            {/* C. Why This Job Matches */}
            <section style={{ marginBottom: 20 }}>
              <h4 style={{ fontSize: '0.85rem', fontWeight: 600, color: 'var(--text-primary)', marginBottom: 8 }}>
                Why this job matches
              </h4>
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', lineHeight: 1.55 }}>
                {selectedMatch.explanation?.summary || selectedMatch.qualificationReason || 'No explanation provided for this match.'}
              </p>
              <div className="jp-row" style={{ marginTop: 10, gap: 6, flexWrap: 'wrap' }}>
                <Badge tone={formatFitLabel(selectedMatch.experienceFit).tone}>
                  Experience: {formatFitLabel(selectedMatch.experienceFit).text}
                </Badge>
                <Badge tone={formatFitLabel(selectedMatch.locationFit).tone}>
                  Location: {formatFitLabel(selectedMatch.locationFit).text}
                </Badge>
                <Badge tone={formatFitLabel(selectedMatch.workModeFit).tone}>
                  Work mode: {formatFitLabel(selectedMatch.workModeFit).text}
                </Badge>
                <Badge tone={formatFitLabel(selectedMatch.graduationFit).tone}>
                  Education: {formatFitLabel(selectedMatch.graduationFit).text}
                </Badge>
              </div>
              {selectedMatch.explanation?.eligibilityNotes ? (
                <p style={{ marginTop: 8, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                  {selectedMatch.explanation.eligibilityNotes}
                </p>
              ) : null}
            </section>

            {/* D. Matched Skills */}
            {((selectedMatch.skills?.matchedRequired?.length ?? 0) > 0 ||
              (selectedMatch.skills?.matchedPreferred?.length ?? 0) > 0) ? (
              <section style={{ marginBottom: 18 }}>
                <h4 style={{ fontSize: '0.85rem', fontWeight: 600, color: 'var(--text-primary)', marginBottom: 8 }}>
                  Matched skills
                </h4>
                <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                  {(selectedMatch.skills?.matchedRequired ?? []).map((sk) => (
                    <Badge key={`mr-${sk}`} tone="positive">{sk}</Badge>
                  ))}
                  {(selectedMatch.skills?.matchedPreferred ?? []).map((sk) => (
                    <Badge key={`mp-${sk}`} tone="accent">{sk} (preferred)</Badge>
                  ))}
                </div>
              </section>
            ) : null}

            {/* E. Skills to Improve */}
            {((selectedMatch.skills?.missingRequired?.length ?? 0) > 0 ||
              (selectedMatch.skills?.missingPreferred?.length ?? 0) > 0) ? (
              <section style={{ marginBottom: 18 }}>
                <h4 style={{ fontSize: '0.85rem', fontWeight: 600, color: 'var(--text-primary)', marginBottom: 8 }}>
                  Skills to improve
                </h4>
                <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                  {(selectedMatch.skills?.missingRequired ?? []).map((sk) => (
                    <Badge key={`xr-${sk}`} tone="warning">{sk} (required)</Badge>
                  ))}
                  {(selectedMatch.skills?.missingPreferred ?? []).map((sk) => (
                    <Badge key={`xp-${sk}`} tone="neutral">{sk} (preferred)</Badge>
                  ))}
                </div>
              </section>
            ) : null}

            {/* F. Match Breakdown */}
            {selectedMatch.factors && selectedMatch.factors.length > 0 ? (
              <section style={{ marginBottom: 18 }}>
                <h4 style={{ fontSize: '0.85rem', fontWeight: 600, color: 'var(--text-primary)', marginBottom: 10 }}>
                  Match breakdown
                </h4>
                <div className="jp-stack" style={{ gap: 10 }}>
                  {selectedMatch.factors.map((f) => {
                    const isUnknown = f.status === 'UNKNOWN' || f.score == null;
                    const weightPct = f.weight != null ? Math.round(f.weight * 100) : null;
                    return (
                      <div key={f.factor}>
                        <div className="jp-row-between" style={{ fontSize: 'var(--text-label)', marginBottom: 4 }}>
                          <span style={{ color: 'var(--text-primary)' }}>
                            {formatFactorName(f.factor)}
                            {weightPct != null ? <span style={{ color: 'var(--text-muted)' }}> ({weightPct}%)</span> : null}
                          </span>
                          <span className="jp-tabular" style={{ color: isUnknown ? 'var(--text-muted)' : 'var(--text-secondary)' }}>
                            {isUnknown ? 'Unknown' : `${Math.round(f.score!)}%`}
                          </span>
                        </div>
                        <div style={{ height: 5, borderRadius: 99, background: 'var(--surface-hover)', overflow: 'hidden' }}>
                          {!isUnknown ? (
                            <div
                              style={{
                                height: '100%',
                                width: `${Math.max(0, Math.min(100, f.score!))}%`,
                                borderRadius: 99,
                                background: f.score! >= 75 ? 'var(--accent-positive)' : f.score! >= 50 ? 'var(--accent-primary)' : 'var(--accent-warning)',
                              }}
                            />
                          ) : null}
                        </div>
                        {f.note ? (
                          <p style={{ marginTop: 3, fontSize: '0.72rem', color: 'var(--text-muted)' }}>{f.note}</p>
                        ) : null}
                      </div>
                    );
                  })}
                </div>
              </section>
            ) : null}

            {/* A. Job Overview Description */}
            <section style={{ paddingTop: 16, borderTop: '1px solid var(--border-subtle)' }}>
              <h4 style={{ fontSize: '0.85rem', fontWeight: 600, color: 'var(--text-primary)', marginBottom: 8 }}>
                Official job description
              </h4>
              {detailLoading ? (
                <div className="jp-stack" style={{ gap: 8 }}>
                  <Skeleton width="95%" height={13} />
                  <Skeleton width="100%" height={13} />
                  <Skeleton width="72%" height={13} />
                </div>
              ) : (
                <p
                  style={{
                    fontSize: 'var(--text-support)',
                    color: 'var(--text-secondary)',
                    whiteSpace: 'pre-line',
                    lineHeight: 1.6,
                  }}
                >
                  {selectedDetail?.description || 'Open the official posting link above to view the full job description.'}
                </p>
              )}
            </section>
          </aside>
        ) : null}
      </div>
    </div>
  );
}
