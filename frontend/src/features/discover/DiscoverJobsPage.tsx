import { useCallback, useMemo, useEffect, useRef, useState } from 'react';
import { collectMapJobs, indexLocations } from './jobAtlas';
import { JobWorldMap } from './JobWorldMap';
import { ApiError } from '../../api/client';
import type { JobMatchItem, PublicJobDetailItem, PublicJobSummaryItem } from '../../api/models';
import { jobsApi, matchesApi } from '../../api/services';
import { useSavedJobs } from '../../state/SavedJobsContext';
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
  const [sort, setSort] = useState('best');
  const [showFilters, setShowFilters] = useState(false);
  const [page, setPage] = useState(0);

  const [items, setJobs] = useState<PublicJobSummaryItem[]>([]);
  const [selection, setSelection] = useState('');
  const [city, setCity] = useState('');
  const [limit, setLimit] = useState(12);
  const regions = useMemo(() => tab === 'all' ? indexLocations(items) : [], [items, tab]);
  const region = regions.find(r => r.code === selection);
  const ids = region?.cities.get(city) ?? region?.ids;
  const [matchMap, setMatchMap] = useState<Record<string, JobMatchItem>>({});
  const filtered = useMemo(() => {
    const list = ids ? items.filter(job => ids.has(job.id)) : items;
    if (sort !== 'best' || tab !== 'all') return list;
    const score = (job: PublicJobSummaryItem) => {
      const match = matchMap[job.id];
      return match?.qualificationStatus === 'QUALIFIED' ? Number(match.matchScore ?? -1) : -1;
    };
    return [...list].sort((a,b) => score(b) - score(a));
  }, [ids, items, matchMap, sort, tab]);
  const jobs = useMemo(() => tab !== 'all' ? items : selection ? filtered.slice(0, limit) : [],
    [tab, items, selection, filtered, limit]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const { savedIds, busyIds, syncStatusForJobIds, toggleSave } = useSavedJobs();

  const [selectedJob, setSelectedJob] = useState<PublicJobSummaryItem | null>(null);
  const [selectedDetail, setSelectedDetail] = useState<PublicJobDetailItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const reqSeq = useRef(0);
  const detailSeq = useRef(0);
  const choose = useCallback((code: string, nextCity = '') => {
    detailSeq.current++;
    setSelectedJob(null);
    setSelectedDetail(null);
    setSelection(code);
    setCity(nextCity);
    setLimit(12);
  }, []);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(t);
  }, [query]);

  // Preload latest matches once (no N+1 per job card). Saved status uses shared SavedJobsContext.
  useEffect(() => {
    let current = true;
    collectMapJobs(page => matchesApi.search({page, size: 100}), () => current)
      .then((matches) => {
        if (!matches || !current) return;
        const next: Record<string, JobMatchItem> = {};
        for (const m of matches) {
          if (m.latest && !m.stale) next[m.jobId] = m;
        }
        setMatchMap(next);
      })
      .catch(() => {});
    return () => { current = false; };
  }, []);

  // Hydrate saved status strictly for currently visible jobs (bounded bulk lookup).
  useEffect(() => {
    if (jobs.length > 0) {
      for (let i = 0; i < jobs.length; i += 100) {
        void syncStatusForJobIds(jobs.slice(i, i + 100).map((j) => j.id));
      }
    }
  }, [jobs, syncStatusForJobIds]);

  const loadJobs = useCallback(async () => {
    const seq = ++reqSeq.current;
    choose('');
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
        const res = await matchesApi.search({page, size: 12, qualifiedOnly: true});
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
        const all = await collectMapJobs(index => jobsApi.search({
          q: debouncedQuery,
          location: locationFilter,
          workMode: workMode || undefined,
          employmentType: employmentType || undefined,
          fresherOnly,
          postedAfter,
          page: index,
          size: 100,
          sort: sort === 'best' ? 'postedAt,desc' : sort,
        }), () => seq === reqSeq.current);
        if (!all || seq !== reqSeq.current) return;
        setJobs(all);
        setTotalElements(all.length);
        setTotalPages(1);
      }
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load job openings.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [tab, debouncedQuery, locationFilter, workMode, employmentType, fresherOnly, postedWindow, page, sort, choose]);

  useEffect(() => {
    loadJobs();
    return () => { reqSeq.current++; };
  }, [loadJobs]);

  const handleSelectJob = async (job: PublicJobSummaryItem) => {
    const seq = ++detailSeq.current;
    setSelectedJob(job);
    setSelectedDetail(null);
    setDetailLoading(true);
    try {
      const detail = await jobsApi.getById(job.id);
      if (detailSeq.current === seq) setSelectedDetail(detail);
    } catch {
      // Preview falls back gracefully to summary data.
    } finally {
      if (detailSeq.current === seq) setDetailLoading(false);
    }
  };

  const handleToggleSave = async (jobId: string) => {
    const res = await toggleSave(jobId);
    if (res.ok) {
      onNotify(res.saved ? 'Job saved.' : 'Job removed from saved jobs.', res.saved ? 'positive' : 'default');
    } else if (res.error) {
      onNotify(res.error, 'negative');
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
    setSort('best');
    setPage(0);
  };

  const activeFilterCount = [locationFilter, workMode, employmentType, postedWindow].filter(Boolean).length + (fresherOnly ? 1 : 0);

  return (
    <div className="jp-reveal">
      <div className="jp-hero-row" style={{ marginBottom: 20 }}>
        <div>
          <h2 className="jp-page-title">Discover Jobs</h2>
          <p className="jp-page-subtitle">
            Explore openings by country or narrow your search to a city.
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
            <option value="best">Best matches first</option>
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

      {tab === 'all' && !loading && !error && items.length > 0 && (
        <JobWorldMap regions={regions} total={items.length} selection={selection} city={city} choose={choose} />
      )}
      {(tab !== 'all' || selection || loading || error || !items.length) && <>
      <div id="ja-results" className="jp-row-between" style={{ marginBottom: 14, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
        <span className="jp-tabular">
          {loading ? 'Searching...' : error ? '' : tab === 'all'
            ? `${city || region?.name || 'All locations'} · ${filtered.length} ${filtered.length === 1 ? 'job' : 'jobs'}`
            : `${totalElements} opportunit${totalElements === 1 ? 'y' : 'ies'} found`}
        </span>
      </div>

      {/* Main Split View */}
      <div className="ja-split" style={{ display: 'grid', gridTemplateColumns: selectedJob ? 'minmax(0, 1.15fr) minmax(0, 0.85fr)' : '1fr', gap: 20, alignItems: 'start' }}>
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
                        loading={busyIds.has(job.id)}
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

          {tab === 'all' && !loading && !error && jobs.length < filtered.length &&
            <Button variant="secondary" onClick={() => setLimit(v => v + 12)}>Show more jobs ({filtered.length - jobs.length} remaining)</Button>}
          {tab !== 'all' && !loading && jobs.length > 0 ? (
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
      </>}
    </div>
  );
}
