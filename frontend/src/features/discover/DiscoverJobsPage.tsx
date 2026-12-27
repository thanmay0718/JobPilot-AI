import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type { JobMatchItem, PublicJobDetailItem, PublicJobSummaryItem } from '../../api/models';
import { jobsApi, matchesApi, savedJobsApi } from '../../api/services';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, SearchIcon } from '../../components/ui/Icons';
import { MatchRing } from '../../components/ui/MatchRing';
import { Badge, EmptyState, ErrorState, Pagination, SegmentedControl, Skeleton } from '../../components/ui/Primitives';

type DiscoveryTab = 'all' | 'eligible' | 'qualified';

function formatLocations(job: PublicJobSummaryItem): string {
  if (!job.locations || job.locations.length === 0) return '';
  return job.locations
    .map((l) => (l.remote ? 'Remote' : l.city || l.rawLocationText || ''))
    .filter(Boolean)
    .slice(0, 2)
    .join(', ');
}

function formatExperience(min: number | null, max: number | null): string {
  if (min == null && max == null) return '';
  if (min != null && max != null) return `${min}–${max} yrs`;
  if (min != null) return `${min}+ yrs`;
  return `Up to ${max} yrs`;
}

function formatRelativeDate(iso: string | null, fallbackIso: string | null): string {
  const value = iso || fallbackIso;
  if (!value) return '';
  const prefix = iso ? 'Posted' : 'Discovered';
  const d = new Date(value);
  const diffHours = Math.max(0, Math.floor((Date.now() - d.getTime()) / 3_600_000));
  if (diffHours < 1) return `${prefix} just now`;
  if (diffHours < 24) return `${prefix} ${diffHours}h ago`;
  const days = Math.floor(diffHours / 24);
  return `${prefix} ${days}d ago`;
}

export function DiscoverJobsPage({
  onNotify,
}: {
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const [tab, setTab] = useState<DiscoveryTab>('all');
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [locationFilter, setLocationFilter] = useState('');
  const [workMode, setWorkMode] = useState('');
  const [employmentType, setEmploymentType] = useState('');
  const [fresherOnly, setFresherOnly] = useState(false);
  const [postedWindow, setPostedWindow] = useState('');
  const [sort, setSort] = useState('postedAt,desc');
  const [showFilters, setShowFilters] = useState(false);
  const [page, setPage] = useState(0);

  const [jobs, setJobs] = useState<PublicJobSummaryItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [matchMap, setMatchMap] = useState<Record<string, JobMatchItem>>({});
  const [savedIds, setSavedIds] = useState<Set<string>>(new Set());
  const [savingId, setSavingId] = useState<string | null>(null);

  const [selectedJob, setSelectedJob] = useState<PublicJobSummaryItem | null>(null);
  const [selectedDetail, setSelectedDetail] = useState<PublicJobDetailItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const reqSeq = useRef(0);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(t);
  }, [query]);

  // Preload saved jobs and latest matches once (no N+1 per job card).
  useEffect(() => {
    savedJobsApi
      .list(200)
      .then((res) => setSavedIds(new Set((res.content ?? []).map((s) => s.jobId))))
      .catch(() => {});
    matchesApi
      .listLatest(100, false)
      .then((res) => {
        const next: Record<string, JobMatchItem> = {};
        for (const m of res.content ?? []) {
          if (m.latest && !m.stale) next[m.jobId] = m;
        }
        setMatchMap(next);
      })
      .catch(() => {});
  }, []);

  const loadJobs = useCallback(async () => {
    const seq = ++reqSeq.current;
    setLoading(true);
    setError(null);
    try {
      if (tab === 'eligible') {
        const res = await jobsApi.eligible(page, 12);
        if (seq !== reqSeq.current) return;
        const list = (res.content ?? []).map((e) => e.job);
        setJobs(list);
        setTotalElements(res.totalElements ?? list.length);
        setTotalPages(Math.max(1, res.totalPages ?? 1));
      } else if (tab === 'qualified') {
        const res = await matchesApi.listLatest(12, true);
        if (seq !== reqSeq.current) return;
        const mapped: PublicJobSummaryItem[] = (res.content ?? []).map((m) => ({
          id: m.jobId,
          companyId: '',
          companyName: m.companyName || 'Employer',
          title: m.jobTitle || 'Role',
          canonicalUrl: m.applicationUrl || '',
          roleCategory: null,
          workMode: m.workMode ?? null,
          employmentType: m.employmentType ?? null,
          experienceMinYears: null,
          experienceMaxYears: null,
          salaryMin: null,
          salaryMax: null,
          salaryCurrency: null,
          postedAt: null,
          firstSeenAt: m.generatedAt,
          locations: m.location ? [{ city: m.location, state: null, countryCode: null, remote: false, rawLocationText: m.location }] : [],
        }));
        setJobs(mapped);
        setTotalElements(res.totalElements ?? mapped.length);
        setTotalPages(Math.max(1, res.totalPages ?? 1));
      } else {
        const postedAfter = postedWindow
          ? new Date(Date.now() - Number(postedWindow) * 86_400_000).toISOString()
          : undefined;
        const res = await jobsApi.search({
          q: debouncedQuery,
          location: locationFilter,
          workMode: workMode || undefined,
          employmentType: employmentType || undefined,
          fresherOnly,
          postedAfter,
          page,
          size: 12,
          sort,
        });
        if (seq !== reqSeq.current) return;
        setJobs(res.content ?? []);
        setTotalElements(res.totalElements ?? 0);
        setTotalPages(Math.max(1, res.totalPages ?? 1));
      }
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load job openings.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [tab, debouncedQuery, locationFilter, workMode, employmentType, fresherOnly, postedWindow, page, sort]);

  useEffect(() => {
    loadJobs();
  }, [loadJobs]);

  const handleSelectJob = async (job: PublicJobSummaryItem) => {
    setSelectedJob(job);
    setSelectedDetail(null);
    setDetailLoading(true);
    try {
      const detail = await jobsApi.getById(job.id);
      setSelectedDetail(detail);
    } catch {
      // Preview falls back gracefully to summary data.
    } finally {
      setDetailLoading(false);
    }
  };

  const handleToggleSave = async (jobId: string) => {
    if (savingId) return;
    const isSaved = savedIds.has(jobId);
    setSavingId(jobId);
    // Reversible optimistic update
    setSavedIds((prev) => {
      const copy = new Set(prev);
      if (isSaved) copy.delete(jobId);
      else copy.add(jobId);
      return copy;
    });
    try {
      if (isSaved) {
        await savedJobsApi.remove(jobId);
        onNotify('Job removed from saved jobs.');
      } else {
        await savedJobsApi.save(jobId);
        onNotify('Job saved.', 'positive');
      }
    } catch (err) {
      // Roll back optimistic change safely on failure.
      setSavedIds((prev) => {
        const copy = new Set(prev);
        if (isSaved) copy.add(jobId);
        else copy.delete(jobId);
        return copy;
      });
      onNotify(err instanceof ApiError ? err.message : 'Unable to update saved job.', 'negative');
    } finally {
      setSavingId(null);
    }
  };

  const clearFilters = () => {
    setQuery('');
    setDebouncedQuery('');
    setLocationFilter('');
    setWorkMode('');
    setEmploymentType('');
    setFresherOnly(false);
    setPostedWindow('');
    setSort('postedAt,desc');
    setPage(0);
  };

  const activeFilterCount = [locationFilter, workMode, employmentType, postedWindow].filter(Boolean).length + (fresherOnly ? 1 : 0);

  return (
    <div className="jp-reveal">
      <div className="jp-hero-row" style={{ marginBottom: 20 }}>
        <div>
          <h2 className="jp-page-title">Discover Jobs</h2>
          <p className="jp-page-subtitle">
            Active opportunities collected from verified Greenhouse, Ashby, and Lever boards.
          </p>
        </div>
        <SegmentedControl
          label="Job discovery view"
          value={tab}
          onChange={(next) => {
            setTab(next);
            setPage(0);
          }}
          options={[
            { value: 'all', label: 'All Active' },
            { value: 'eligible', label: 'Eligible for Me' },
            { value: 'qualified', label: 'Qualified' },
          ]}
        />
      </div>

      {/* Search & Quick Filter Bar */}
      <div className="jp-card" style={{ padding: 16, marginBottom: 20 }}>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <div className="jp-input-wrap" style={{ flex: '1 1 260px' }}>
            <span className="jp-input-icon"><SearchIcon size={15} /></span>
            <input
              className="jp-input jp-input--with-icon"
              placeholder="Search jobs, companies, skills or locations"
              aria-label="Search jobs"
              value={query}
              onChange={(e) => {
                setQuery(e.target.value);
                if (tab !== 'all') setTab('all');
              }}
            />
          </div>

          <select
            className="jp-select"
            style={{ width: 170 }}
            aria-label="Sort jobs"
            value={sort}
            onChange={(e) => {
              setSort(e.target.value);
              setPage(0);
            }}
          >
            <option value="postedAt,desc">Newest posted</option>
            <option value="title,asc">Job title (A–Z)</option>
          </select>

          <Button variant="secondary" size="md" onClick={() => setShowFilters((v) => !v)}>
            Filters{activeFilterCount > 0 ? ` (${activeFilterCount})` : ''}
          </Button>
          {activeFilterCount > 0 || query ? (
            <Button variant="ghost" size="sm" onClick={clearFilters}>
              Clear all
            </Button>
          ) : null}
        </div>

        {showFilters ? (
          <div className="jp-form-grid-2" style={{ marginTop: 14, paddingTop: 14, borderTop: '1px solid var(--border-subtle)', gap: 12 }}>
            <div className="jp-field">
              <label htmlFor="flt-loc" className="jp-field__label">Location</label>
              <input
                id="flt-loc"
                className="jp-input"
                placeholder="e.g. Hyderabad, Bengaluru, Remote"
                value={locationFilter}
                onChange={(e) => {
                  setLocationFilter(e.target.value);
                  setPage(0);
                }}
              />
            </div>

            <div className="jp-field">
              <label htmlFor="flt-mode" className="jp-field__label">Work mode</label>
              <select
                id="flt-mode"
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
              <label htmlFor="flt-type" className="jp-field__label">Employment type</label>
              <select
                id="flt-type"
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
              <label htmlFor="flt-date" className="jp-field__label">Date posted</label>
              <select
                id="flt-date"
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

            <label className="jp-check">
              <input
                type="checkbox"
                checked={fresherOnly}
                onChange={(e) => {
                  setFresherOnly(e.target.checked);
                  setPage(0);
                }}
              />
              <span>Fresher friendly (0–1 year)</span>
            </label>
          </div>
        ) : null}
      </div>

      {/* Results Header */}
      <div className="jp-row-between" style={{ marginBottom: 14, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
        <span className="jp-tabular">
          {loading ? 'Searching…' : `${totalElements} opportunit${totalElements === 1 ? 'y' : 'ies'} found`}
        </span>
      </div>

      {/* Main Split View */}
      <div style={{ display: 'grid', gridTemplateColumns: selectedJob ? 'minmax(0, 1.15fr) minmax(0, 0.85fr)' : '1fr', gap: 20, alignItems: 'start' }}>
        <div className="jp-stack" style={{ gap: 12 }}>
          {error ? (
            <ErrorState title="Could not load jobs" description={error} onRetry={loadJobs} />
          ) : loading ? (
            [0, 1, 2, 3].map((i) => (
              <div key={i} className="jp-card jp-stack">
                <Skeleton width="55%" height={18} />
                <Skeleton width="35%" height={13} />
                <Skeleton width="80%" height={13} />
              </div>
            ))
          ) : jobs.length === 0 ? (
            <EmptyState
              title="No opportunities match these filters"
              description="Try broadening your search, location, or work mode preferences."
              actionLabel="Clear filters"
              onAction={clearFilters}
            />
          ) : (
            jobs.map((job) => {
              const match = matchMap[job.id];
              const isSaved = savedIds.has(job.id);
              const locText = formatLocations(job);
              const expText = formatExperience(job.experienceMinYears, job.experienceMaxYears);
              const dateText = formatRelativeDate(job.postedAt, job.firstSeenAt);
              const isSelected = selectedJob?.id === job.id;

              return (
                <article
                  key={job.id}
                  className={`jp-card jp-card--interactive ${isSelected ? 'jp-card--elevated' : ''}`}
                  style={{
                    padding: '18px 20px',
                    borderColor: isSelected ? 'var(--border-focus)' : undefined,
                    cursor: 'pointer',
                  }}
                  onClick={() => handleSelectJob(job)}
                >
                  <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 12 }}>
                    <div style={{ minWidth: 0 }}>
                      <h3 style={{ fontSize: 'var(--text-card)', fontWeight: 600, color: 'var(--text-primary)' }}>
                        {job.title}
                      </h3>
                      <p style={{ marginTop: 3, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                        {job.companyName}
                      </p>
                    </div>
                    {match ? (
                      <Badge tone={match.qualificationStatus === 'QUALIFIED' ? 'positive' : 'accent'}>
                        {Math.round(Number(match.matchScore))}% match
                      </Badge>
                    ) : null}
                  </div>

                  <div className="jp-row" style={{ marginTop: 12, gap: 6 }}>
                    {locText ? <Badge tone="neutral">{locText}</Badge> : null}
                    {job.workMode && job.workMode !== 'UNSPECIFIED' ? <Badge tone="neutral">{job.workMode}</Badge> : null}
                    {job.employmentType && job.employmentType !== 'UNKNOWN' ? <Badge tone="neutral">{job.employmentType.replace(/_/g, ' ')}</Badge> : null}
                    {expText ? <Badge tone="neutral">{expText}</Badge> : null}
                  </div>

                  <div className="jp-row-between" style={{ marginTop: 14 }}>
                    <span style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>{dateText}</span>
                    <div className="jp-row" onClick={(e) => e.stopPropagation()}>
                      <Button variant="ghost" size="sm" onClick={() => handleSelectJob(job)}>
                        View details
                      </Button>
                      <Button
                        variant={isSaved ? 'accent' : 'secondary'}
                        size="sm"
                        loading={savingId === job.id}
                        onClick={() => handleToggleSave(job.id)}
                      >
                        {isSaved ? 'Saved' : 'Save'}
                      </Button>
                    </div>
                  </div>
                </article>
              );
            })
          )}

          {!loading && jobs.length > 0 ? (
            <div style={{ marginTop: 8 }}>
              <Pagination
                page={page + 1}
                totalPages={totalPages}
                onChange={(p) => setPage(p - 1)}
              />
            </div>
          ) : null}
        </div>

        {/* Compact Job Preview Panel */}
        {selectedJob ? (
          <aside className="jp-card jp-card--elevated" style={{ position: 'sticky', top: 84, padding: 24 }}>
            <div className="jp-row-between" style={{ alignItems: 'flex-start', marginBottom: 14 }}>
              <div>
                <h3 style={{ fontSize: '1.15rem', fontWeight: 600 }}>{selectedJob.title}</h3>
                <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                  {selectedJob.companyName}
                </p>
              </div>
              {matchMap[selectedJob.id] ? (
                <MatchRing score={Number(matchMap[selectedJob.id]!.matchScore)} size={66} />
              ) : null}
            </div>

            {selectedJob.canonicalUrl || selectedDetail?.canonicalUrl ? (
              <div className="jp-row" style={{ marginBottom: 18 }}>
                <a
                  href={selectedDetail?.canonicalUrl || selectedJob.canonicalUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="jp-btn jp-btn--primary jp-btn--sm"
                >
                  View official posting <ArrowUpRightIcon size={14} />
                </a>
                <Button
                  variant={savedIds.has(selectedJob.id) ? 'accent' : 'secondary'}
                  size="sm"
                  onClick={() => handleToggleSave(selectedJob.id)}
                >
                  {savedIds.has(selectedJob.id) ? 'Saved' : 'Save job'}
                </Button>
                <Button variant="ghost" size="sm" onClick={() => setSelectedJob(null)}>
                  Close
                </Button>
              </div>
            ) : null}

            {matchMap[selectedJob.id]?.skills ? (
              <div className="jp-row" style={{ gap: 6, marginBottom: 16 }}>
                {(matchMap[selectedJob.id]!.skills?.matchedRequired ?? []).slice(0, 5).map((sk) => (
                  <Badge key={sk} tone="positive">{sk}</Badge>
                ))}
                {(matchMap[selectedJob.id]!.skills?.missingRequired ?? []).slice(0, 3).map((sk) => (
                  <Badge key={sk} tone="warning">Missing: {sk}</Badge>
                ))}
              </div>
            ) : null}

            {detailLoading ? (
              <div className="jp-stack">
                <Skeleton width="90%" height={14} />
                <Skeleton width="100%" height={14} />
                <Skeleton width="70%" height={14} />
              </div>
            ) : (
              <p
                style={{
                  fontSize: 'var(--text-support)',
                  color: 'var(--text-secondary)',
                  whiteSpace: 'pre-line',
                  maxHeight: 340,
                  overflowY: 'auto',
                  lineHeight: 1.6,
                }}
              >
                {selectedDetail?.description || 'Open the official posting link above to view the full job description.'}
              </p>
            )}
          </aside>
        ) : null}
      </div>
    </div>
  );
}
