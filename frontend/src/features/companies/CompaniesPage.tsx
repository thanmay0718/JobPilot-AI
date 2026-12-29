import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type {
  CompanyDetailResponse,
  CompanyDirectoryResponse,
  CompanyFilterOptionsResponse,
  CompanyHistoryResponse,
  CompanyInsightsResponse,
  PublicJobSummaryItem,
} from '../../api/models';
import { companiesApi, jobsApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { MatchRing } from '../../components/ui/MatchRing';
import { Badge, EmptyState } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';
import { useSavedJobs } from '../../state/SavedJobsContext';
import { humanizeLabel, formatRelativeTimestamp } from '../analytics/analyticsUtils';
import {
  buildCompanyQueryString,
  formatBestMatchScore,
  getCompanyInitials,
  isSafeExternalUrl,
} from './companyUtils';

type ProfileTab = 'overview' | 'openings' | 'matches' | 'skills' | 'history';

export interface CompaniesPageProps {
  selectedCompanyId: string | null;
  onSelectCompany: (id: string | null) => void;
  onAnalyzeJob: (jobId: string) => void;
  onNavigateApplications: () => void;
  onNotify?: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}

export function CompaniesPage({ selectedCompanyId, onSelectCompany, onAnalyzeJob, onNavigateApplications, onNotify }: CompaniesPageProps) {
  const { user } = useAuth();
  const { isSaved, toggleSave, syncStatusForJobIds } = useSavedJobs();

  // Directory state
  const [directory, setDirectory] = useState<CompanyDirectoryResponse | null>(null);
  const [filterOpts, setFilterOpts] = useState<CompanyFilterOptionsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [viewMode, setViewMode] = useState<'grid' | 'list'>('grid');
  const [showFilters, setShowFilters] = useState(false);

  // Filters
  const [q, setQ] = useState('');
  const [debouncedQ, setDebouncedQ] = useState('');
  const [industry, setIndustry] = useState('');
  const [sizeCategory, setSizeCategory] = useState('');
  const [location, setLocation] = useState('');
  const [debouncedLocation, setDebouncedLocation] = useState('');
  const [workMode, setWorkMode] = useState('');
  const [employmentType, setEmploymentType] = useState('');
  const [fresherOnly, setFresherOnly] = useState(false);
  const [hasOpenings, setHasOpenings] = useState(false);
  const [hasQualifiedMatches, setHasQualifiedMatches] = useState(false);
  const [previouslyApplied, setPreviouslyApplied] = useState(false);
  const [sortBy, setSortBy] = useState('relevant');
  const [page, setPage] = useState(0);

  // Selected company profile state
  const [profileTab, setProfileTab] = useState<ProfileTab>('overview');
  const [detail, setDetail] = useState<CompanyDetailResponse | null>(null);
  const [insights, setInsights] = useState<CompanyInsightsResponse | null>(null);
  const [history, setHistory] = useState<CompanyHistoryResponse | null>(null);
  const [companyJobs, setCompanyJobs] = useState<PublicJobSummaryItem[]>([]);
  const [jobsPage, setJobsPage] = useState(0);
  const [jobsTotal, setJobsTotal] = useState(0);
  const [jobsTotalPages, setJobsTotalPages] = useState(0);
  const [jobsLoading, setJobsLoading] = useState(false);
  const [jobsError, setJobsError] = useState<string | null>(null);
  const [insightsError, setInsightsError] = useState<string | null>(null);
  const [historyError, setHistoryError] = useState<string | null>(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const [profileError, setProfileError] = useState<string | null>(null);

  const dirSeqRef = useRef(0);
  const jobsSeqRef = useRef(0);

  // Reset user-scoped state on account switch
  useEffect(() => {
    dirSeqRef.current += 1;
    setDirectory(null);
    setDetail(null);
    setInsights(null);
    setHistory(null);
    setCompanyJobs([]);
    setPage(0);
  }, [user?.id]);

  // Debounce text filters
  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQ(q);
      setPage(0);
    }, 280);
    return () => window.clearTimeout(t);
  }, [q]);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedLocation(location);
      setPage(0);
    }, 280);
    return () => window.clearTimeout(t);
  }, [location]);

  // Load filter options once
  useEffect(() => {
    companiesApi.filters().then(setFilterOpts).catch(() => {});
  }, []);

  const queryString = useMemo(
    () =>
      buildCompanyQueryString({
        q: debouncedQ,
        industry,
        sizeCategory,
        location: debouncedLocation,
        workMode,
        employmentType,
        fresherOnly,
        hasOpenings,
        hasQualifiedMatches,
        previouslyApplied,
        sortBy,
        page,
        size: 12,
      }),
    [
      debouncedQ,
      industry,
      sizeCategory,
      debouncedLocation,
      workMode,
      employmentType,
      fresherOnly,
      hasOpenings,
      hasQualifiedMatches,
      previouslyApplied,
      sortBy,
      page,
    ]
  );

  const loadDirectory = useCallback(async () => {
    const seq = ++dirSeqRef.current;
    setLoading(true);
    setError(null);
    try {
      const res = await companiesApi.list(queryString);
      if (seq !== dirSeqRef.current) return;
      setDirectory(res);
    } catch (err) {
      if (seq !== dirSeqRef.current) return;
      setError(err instanceof Error ? err.message : 'Unable to load companies.');
    } finally {
      if (seq === dirSeqRef.current) setLoading(false);
    }
  }, [queryString]);

  useEffect(() => {
    void loadDirectory();
  }, [loadDirectory]);

  const loadCompanyJobs = useCallback(async (companyId: string, pageNum: number) => {
    const seq = ++jobsSeqRef.current;
    setJobsLoading(true);
    setJobsError(null);
    try {
      const res = await jobsApi.search({ companyId, page: pageNum, size: 20 });
      if (seq !== jobsSeqRef.current) return;
      const list = res.content ?? [];
      setCompanyJobs(list);
      setJobsTotal(res.totalElements ?? 0);
      setJobsTotalPages(res.totalPages ?? 0);
      setJobsPage(res.number ?? pageNum);
      if (list.length > 0) {
        void syncStatusForJobIds(list.map((j) => j.id));
      }
    } catch (err) {
      if (seq !== jobsSeqRef.current) return;
      setJobsError(err instanceof Error ? err.message : 'Unable to load company openings.');
      setCompanyJobs([]);
    } finally {
      if (seq === jobsSeqRef.current) setJobsLoading(false);
    }
  }, [syncStatusForJobIds]);

  const [detailsRetry, retryDetails] = useState(0);
  const [insightsRetry, retryInsights] = useState(0);
  const [historyRetry, retryHistory] = useState(0);

  useEffect(() => {
    if (!selectedCompanyId) return;
    const companyId = selectedCompanyId;
    setProfileTab('overview');
    setJobsPage(0);
    setJobsTotal(0);
    setJobsTotalPages(0);

    setProfileLoading(true);
    setProfileError(null);
    setInsightsError(null);
    setHistoryError(null);
    setDetail(null);
    setInsights(null);
    setHistory(null);
    setCompanyJobs([]);

    void loadCompanyJobs(companyId, 0);
    return () => { jobsSeqRef.current += 1; };
  }, [selectedCompanyId, loadCompanyJobs]);

  useEffect(() => {
    if (!selectedCompanyId) return;
    const companyId = selectedCompanyId;
    let active = true;
    setProfileError(null);
    setProfileLoading(true);
    companiesApi.detail(companyId)
      .then((d) => {
        if (active) setDetail(d);
      })
      .catch((err) => {
        if (active) {
          setProfileError(err instanceof Error ? err.message : 'Unable to load company profile.');
        }
      })
      .finally(() => {
        if (active) setProfileLoading(false);
      });
    return () => { active = false; };
  }, [selectedCompanyId, detailsRetry]);

  useEffect(() => {
    if (!selectedCompanyId) return;
    const companyId = selectedCompanyId;
    let active = true;
    setInsightsError(null);
    companiesApi.insights(companyId)
      .then((ins) => {
        if (active) setInsights(ins);
      })
      .catch((err) => {
        if (active) {
          setInsightsError(err instanceof Error ? err.message : 'Unable to load skill insights.');
        }
      });
    return () => { active = false; };
  }, [selectedCompanyId, insightsRetry]);

  useEffect(() => {
    if (!selectedCompanyId) return;
    const companyId = selectedCompanyId;
    let active = true;
    setHistoryError(null);
    companiesApi.history(companyId)
      .then((hist) => {
        if (active) setHistory(hist);
      })
      .catch((err) => {
        if (active) {
          setHistoryError(err instanceof Error ? err.message : 'Unable to load application history.');
        }
      });
    return () => { active = false; };
  }, [selectedCompanyId, historyRetry]);


  const resetFilters = () => {
    setQ('');
    setIndustry('');
    setSizeCategory('');
    setLocation('');
    setWorkMode('');
    setEmploymentType('');
    setFresherOnly(false);
    setHasOpenings(false);
    setHasQualifiedMatches(false);
    setPreviouslyApplied(false);
    setSortBy('relevant');
    setPage(0);
  };

  // Dedicated Company Profile View
  if (selectedCompanyId) {
    return (
      <div className="jp-analytics jp-reveal">
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
          <Button variant="secondary" size="sm" onClick={() => onSelectCompany(null)}>
            ← Back to Companies
          </Button>
          {detail ? (
            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              {isSafeExternalUrl(detail.officialWebsite) ? (
                <a href={detail.officialWebsite!} target="_blank" rel="noopener noreferrer" className="jp-analytics__chip">
                  Official Website ↗
                </a>
              ) : null}
              {isSafeExternalUrl(detail.careersUrl) ? (
                <a href={detail.careersUrl!} target="_blank" rel="noopener noreferrer" className="jp-analytics__chip">
                  Verified Careers Page ↗
                </a>
              ) : (
                <span className="jp-analytics__chip">Official careers page verification pending</span>
              )}
            </div>
          ) : null}
        </div>

        {profileLoading ? (
          <div className="jp-analytics__skeleton" style={{ height: 220 }} />
        ) : profileError ? (
          <EmptyState
            title="Company profile unavailable"
            description={profileError}
            actionLabel="Retry"
            onAction={() => retryDetails(n => n + 1)}
          />
        ) : detail ? (
          <>
            <div className="jp-analytics__panel">
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 16, flexWrap: 'wrap' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                  <div
                    aria-hidden="true"
                    style={{
                      width: 52,
                      height: 52,
                      borderRadius: 14,
                      background: '#1c1c1e',
                      border: '1px solid rgba(255,255,255,0.12)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      fontWeight: 600,
                      fontSize: '1.1rem',
                    }}
                  >
                    {getCompanyInitials(detail.name)}
                  </div>
                  <div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                      <h2 className="jp-analytics__title" style={{ fontSize: '1.5rem' }}>{detail.name}</h2>
                      <Badge tone="positive">Verified Company</Badge>
                    </div>
                    <p style={{ margin: '4px 0 0', fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
                      {humanizeLabel(detail.industry)} · {detail.headquartersLocation ?? 'Location unavailable'}
                      {detail.companySizeCategory ? ` · ${humanizeLabel(detail.companySizeCategory)}` : ''}
                    </p>
                  </div>
                </div>

                <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                  {detail.bestMatchScore !== null ? (
                    <MatchRing score={Math.round(detail.bestMatchScore)} size={66} />
                  ) : (
                    <span className="jp-analytics__chip">Not analyzed</span>
                  )}
                </div>
              </div>

              {detail.description ? (
                <p style={{ margin: 0, fontSize: '0.84rem', color: 'var(--text-secondary)', lineHeight: 1.55 }}>
                  {detail.description}
                </p>
              ) : null}

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))', gap: 10 }}>
                <div className="jp-analytics__compare-card">
                  <span className="jp-analytics__kpi-label">Active Openings</span>
                  <strong style={{ fontSize: '1.25rem' }}>{detail.activeOpenings}</strong>
                </div>
                <div className="jp-analytics__compare-card">
                  <span className="jp-analytics__kpi-label">Qualified Matches</span>
                  <strong style={{ fontSize: '1.25rem', color: detail.qualifiedMatches > 0 ? '#30D158' : undefined }}>{detail.qualifiedMatches}</strong>
                </div>
                <div className="jp-analytics__compare-card">
                  <span className="jp-analytics__kpi-label">Best Current Match</span>
                  <strong style={{ fontSize: '1.25rem' }}>{formatBestMatchScore(detail.bestMatchScore, detail.analyzedJobsCount)}</strong>
                </div>
                <div className="jp-analytics__compare-card">
                  <span className="jp-analytics__kpi-label">Your Submissions</span>
                  <strong style={{ fontSize: '1.25rem' }}>{detail.submittedApplicationsCount}</strong>
                </div>
              </div>
            </div>

            <div className="jp-analytics__tabs" role="tablist">
              {([
                { id: 'overview', label: 'Overview' },
                { id: 'openings', label: `Open Positions (${companyJobs.length})` },
                { id: 'matches', label: 'Your Matches' },
                { id: 'skills', label: 'Skills & Requirements' },
                { id: 'history', label: 'Application History' },
              ] as { id: ProfileTab; label: string }[]).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  role="tab"
                  aria-selected={profileTab === t.id}
                  className="jp-analytics__tab"
                  data-active={profileTab === t.id}
                  onClick={() => setProfileTab(t.id)}
                >
                  {t.label}
                </button>
              ))}
            </div>

            {profileTab === 'overview' ? (
              <div className="jp-analytics__grid-2">
                <div className="jp-analytics__panel">
                  <h3 className="jp-analytics__panel-title">Why This Company Matches</h3>
                  {detail.recommendationReasons.length ? (
                    <ul style={{ margin: 0, paddingLeft: 18, color: 'var(--text-secondary)', fontSize: '0.84rem', lineHeight: 1.65 }}>
                      {detail.recommendationReasons.map((r) => <li key={r}>{r}</li>)}
                    </ul>
                  ) : (
                    <p style={{ margin: 0, fontSize: '0.82rem', color: 'var(--text-muted)' }}>No matching evidence available yet.</p>
                  )}
                </div>
                <div className="jp-analytics__panel">
                  <h3 className="jp-analytics__panel-title">Active Locations & Roles</h3>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                    {detail.activeLocations.map((loc) => <span key={loc} className="jp-analytics__chip">{loc}</span>)}
                    {detail.roleTags.map((tag) => <span key={tag} className="jp-analytics__chip">{tag}</span>)}
                    {!detail.activeLocations.length && !detail.roleTags.length ? (
                      <span style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>No active openings currently recorded.</span>
                    ) : null}
                  </div>
                </div>
              </div>
            ) : null}

            {profileTab === 'openings' ? (
              jobsLoading ? (
                <div className="jp-analytics__skeleton" style={{ height: 180 }} />
              ) : jobsError ? (
                <EmptyState
                  title="Unable to load open positions"
                  description={jobsError}
                  actionLabel="Retry"
                  onAction={() => void loadCompanyJobs(selectedCompanyId, jobsPage)}
                />
              ) : companyJobs.length === 0 ? (
                <EmptyState title="No active openings currently recorded" description="Check the official careers page or explore other verified companies." />
              ) : (
                <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
                  <div style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
                    Showing {jobsPage * 20 + 1}–{Math.min(jobsTotal, jobsPage * 20 + companyJobs.length)} of {jobsTotal} opening{jobsTotal === 1 ? '' : 's'}
                  </div>
                  <div className="jp-analytics__insights-grid">
                    {companyJobs.map((job) => {
                      const saved = isSaved(job.id);
                      return (
                        <div key={job.id} className="jp-analytics__compare-card">
                          <div>
                            <strong style={{ fontSize: '0.94rem' }}>{job.title}</strong>
                            <p style={{ margin: '4px 0 0', fontSize: '0.76rem', color: 'var(--text-muted)' }}>
                              {humanizeLabel(job.workMode)} · {humanizeLabel(job.employmentType)}
                            </p>
                          </div>
                          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                            <Button variant="secondary" size="sm" onClick={() => onAnalyzeJob(job.id)}>
                              Analyze Resume
                            </Button>
                            <Button
                              variant="ghost"
                              size="sm"
                              onClick={async () => {
                                try {
                                  await toggleSave(job.id);
                                  onNotify?.(saved ? 'Removed from Saved Jobs.' : 'Saved job.', 'default');
                                } catch {
                                  onNotify?.('Unable to update saved job.', 'negative');
                                }
                              }}
                            >
                              {saved ? 'Saved' : 'Save'}
                            </Button>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                  {jobsTotalPages > 1 ? (
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
                        Page {jobsPage + 1} of {jobsTotalPages}
                      </span>
                      <div style={{ display: 'flex', gap: 8 }}>
                        <Button variant="secondary" size="sm" disabled={jobsPage <= 0} onClick={() => void loadCompanyJobs(selectedCompanyId, jobsPage - 1)}>Prev</Button>
                        <Button variant="secondary" size="sm" disabled={jobsPage + 1 >= jobsTotalPages} onClick={() => void loadCompanyJobs(selectedCompanyId, jobsPage + 1)}>Next</Button>
                      </div>
                    </div>
                  ) : null}
                </div>
              )
            ) : null}

            {profileTab === 'matches' ? (
              insightsError ? (
                <EmptyState title="Unable to load match intelligence" description={insightsError} actionLabel="Retry" onAction={() => retryInsights(n => n + 1)} />
              ) : insights ? (
                <div className="jp-analytics__panel">
                <h3 className="jp-analytics__panel-title">Your Match Summary</h3>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12 }}>
                  <div className="jp-analytics__compare-card">
                    <span className="jp-analytics__kpi-label">Analyzed Jobs</span>
                    <strong>{insights.analyzedJobsCount} / {insights.activeOpenings}</strong>
                  </div>
                  <div className="jp-analytics__compare-card">
                    <span className="jp-analytics__kpi-label">Qualified</span>
                    <strong style={{ color: '#30D158' }}>{insights.qualifiedMatches}</strong>
                  </div>
                  <div className="jp-analytics__compare-card">
                    <span className="jp-analytics__kpi-label">Below Threshold</span>
                    <strong>{insights.belowThresholdMatches}</strong>
                  </div>
                  <div className="jp-analytics__compare-card">
                    <span className="jp-analytics__kpi-label">Average Match</span>
                    <strong>{formatBestMatchScore(insights.averageMatchScore, insights.analyzedJobsCount)}</strong>
                  </div>
                </div>
                <div className="jp-analytics__methodology">{insights.methodologyNote}</div>
              </div>
              ) : (
                <div className="jp-analytics__skeleton" style={{ height: 140 }} />
              )
            ) : null}

            {profileTab === 'skills' ? (
              insightsError ? (
                <EmptyState title="Unable to load skill intelligence" description={insightsError} actionLabel="Retry" onAction={() => retryInsights(n => n + 1)} />
              ) : insights ? (
              <div className="jp-analytics__grid-2">
                <div className="jp-analytics__panel">
                  <h3 className="jp-analytics__panel-title">Frequently Required Skills</h3>
                  {insights.requiredSkills.length === 0 ? (
                    <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-muted)' }}>No analyzed skill evidence available yet.</p>
                  ) : (
                    <div className="jp-analytics__bars">
                      {insights.requiredSkills.map((sk) => (
                        <div key={sk.skillKey} className="jp-analytics__bar-row">
                          <div className="jp-analytics__bar-head">
                            <span>{sk.skillName}</span>
                            <span style={{ color: 'var(--text-muted)', fontSize: '0.74rem' }}>
                              Required in {sk.requiredInJobs} / {insights.analyzedJobsCount} · Matched {sk.matchedInJobs}
                            </span>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
                <div className="jp-analytics__panel">
                  <h3 className="jp-analytics__panel-title">Missing Required Evidence</h3>
                  {insights.missingRequiredSkills.length === 0 ? (
                    <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-muted)' }}>No missing required skill evidence detected.</p>
                  ) : (
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                      {insights.missingRequiredSkills.map((sk) => (
                        <span key={sk.skillKey} className="jp-analytics__chip">
                          {sk.skillName} ({sk.missingRequiredInJobs})
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              </div>
              ) : (
                <div className="jp-analytics__skeleton" style={{ height: 140 }} />
              )
            ) : null}

            {profileTab === 'history' ? (
              historyError ? (
                <EmptyState title="Unable to load application history" description={historyError} actionLabel="Retry" onAction={() => retryHistory(n => n + 1)} />
              ) : history ? (
              <div className="jp-analytics__panel">
                <div className="jp-analytics__panel-head">
                  <div>
                    <h3 className="jp-analytics__panel-title">Your Personal Application History</h3>
                    <p className="jp-analytics__panel-desc">
                      {history.totalSubmitted} submitted · {history.activeApplications} active · {history.interviewMilestones} interviews · {history.offersReceived} offers
                    </p>
                  </div>
                  <Button variant="secondary" size="sm" onClick={onNavigateApplications}>
                    Open Application Tracker
                  </Button>
                </div>

                {history.applications.length === 0 ? (
                  <EmptyState title="No application history yet" description="Applications you track for this company will appear here." />
                ) : (
                  <div className="jp-analytics__table-wrap">
                    <table className="jp-analytics__table">
                      <thead>
                        <tr>
                          <th>Job Title</th>
                          <th>Status</th>
                          <th>Applied</th>
                          <th>Resume Snapshot</th>
                          <th>Match Snapshot</th>
                        </tr>
                      </thead>
                      <tbody>
                        {history.applications.map((a) => (
                          <tr key={a.applicationId}>
                            <td style={{ fontWeight: 500 }}>{a.jobTitle}</td>
                            <td>{humanizeLabel(a.status)}</td>
                            <td>{formatRelativeTimestamp(a.appliedAt)}</td>
                            <td>{a.snapshotResumeName ?? 'Not recorded'}</td>
                            <td>{a.snapshotMatchScore !== null ? `${a.snapshotMatchScore}%` : '—'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
                <div className="jp-analytics__methodology">{history.methodologyNote}</div>
              </div>
              ) : (
                <div className="jp-analytics__skeleton" style={{ height: 140 }} />
              )
            ) : null}
          </>
        ) : null}
      </div>
    );
  }

  // Directory View
  return (
    <div className="jp-analytics jp-reveal">
      <div className="jp-analytics__hero">
        <div>
          <h2 className="jp-analytics__title">Explore companies.</h2>
          <p className="jp-analytics__subtitle">
            Discover verified opportunities aligned with your skills and career goals.
          </p>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <Button variant={viewMode === 'grid' ? 'primary' : 'secondary'} size="sm" onClick={() => setViewMode('grid')}>Grid</Button>
          <Button variant={viewMode === 'list' ? 'primary' : 'secondary'} size="sm" onClick={() => setViewMode('list')}>List</Button>
        </div>
      </div>

      {directory ? (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 12 }}>
          <div className="jp-analytics__kpi-card">
            <span className="jp-analytics__kpi-label">Verified Companies (All)</span>
            <span className="jp-analytics__kpi-value">{directory.summary.totalVerifiedCompanies}</span>
          </div>
          <div className="jp-analytics__kpi-card">
            <span className="jp-analytics__kpi-label">With Active Openings</span>
            <span className="jp-analytics__kpi-value">{directory.summary.companiesWithOpenings}</span>
          </div>
          <div className="jp-analytics__kpi-card">
            <span className="jp-analytics__kpi-label">With Qualified Matches</span>
            <span className="jp-analytics__kpi-value">{directory.summary.companiesWithQualifiedMatches}</span>
          </div>
          <div className="jp-analytics__kpi-card">
            <span className="jp-analytics__kpi-label">Previously Applied</span>
            <span className="jp-analytics__kpi-value">{directory.summary.companiesPreviouslyApplied}</span>
          </div>
        </div>
      ) : null}

      <section className="jp-analytics__filters" aria-label="Company directory filters">
        <div className="jp-analytics__filter-row">
          <input
            className="jp-analytics__input"
            style={{ flex: 1, minWidth: 220 }}
            placeholder="Search verified companies…"
            value={q}
            onChange={(e) => setQ(e.target.value)}
          />
          <select className="jp-analytics__select" value={sortBy} onChange={(e) => { setSortBy(e.target.value); setPage(0); }}>
            <option value="relevant">Sort: Most relevant</option>
            <option value="best_match">Sort: Best match</option>
            <option value="openings">Sort: Most openings</option>
            <option value="recent">Sort: Recently posted</option>
            <option value="name_asc">Sort: Name A–Z</option>
            <option value="name_desc">Sort: Name Z–A</option>
          </select>
          <Button variant="secondary" size="sm" onClick={() => setShowFilters((v) => !v)}>
            {showFilters ? 'Hide Filters' : 'Filters'}
          </Button>
          <Button variant="ghost" size="sm" onClick={resetFilters}>Reset</Button>
        </div>

        {showFilters ? (
          <div className="jp-analytics__filter-grid">
            <div className="jp-analytics__field">
              <label htmlFor="co-ind">Industry</label>
              <select id="co-ind" className="jp-analytics__select" value={industry} onChange={(e) => { setIndustry(e.target.value); setPage(0); }}>
                <option value="">All industries</option>
                {(filterOpts?.industries ?? []).map((i) => <option key={i} value={i}>{humanizeLabel(i)}</option>)}
              </select>
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="co-size">Company Size</label>
              <select id="co-size" className="jp-analytics__select" value={sizeCategory} onChange={(e) => { setSizeCategory(e.target.value); setPage(0); }}>
                <option value="">All sizes</option>
                {(filterOpts?.sizeCategories ?? []).map((s) => <option key={s} value={s}>{humanizeLabel(s)}</option>)}
              </select>
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="co-loc">Job Location</label>
              <input id="co-loc" className="jp-analytics__input" placeholder="e.g., Bengaluru, Hyd…" value={location} onChange={(e) => setLocation(e.target.value)} />
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="co-wm">Work Mode</label>
              <select id="co-wm" className="jp-analytics__select" value={workMode} onChange={(e) => { setWorkMode(e.target.value); setPage(0); }}>
                <option value="">All modes</option>
                {(filterOpts?.workModes ?? []).map((w) => <option key={w} value={w}>{humanizeLabel(w)}</option>)}
              </select>
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="co-emp">Employment Type</label>
              <select id="co-emp" className="jp-analytics__select" value={employmentType} onChange={(e) => { setEmploymentType(e.target.value); setPage(0); }}>
                <option value="">All types</option>
                {(filterOpts?.employmentTypes ?? []).map((et) => <option key={et} value={et}>{humanizeLabel(et)}</option>)}
              </select>
            </div>
            <div style={{ display: 'flex', flexDirection: 'column', justifyContent: 'center', gap: 6, fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
              <label><input type="checkbox" checked={hasOpenings} onChange={(e) => { setHasOpenings(e.target.checked); setPage(0); }} /> Has active openings</label>
              <label><input type="checkbox" checked={hasQualifiedMatches} onChange={(e) => { setHasQualifiedMatches(e.target.checked); setPage(0); }} /> Qualified matches</label>
              <label><input type="checkbox" checked={fresherOnly} onChange={(e) => { setFresherOnly(e.target.checked); setPage(0); }} /> Fresher friendly</label>
              <label><input type="checkbox" checked={previouslyApplied} onChange={(e) => { setPreviouslyApplied(e.target.checked); setPage(0); }} /> Previously applied</label>
            </div>
          </div>
        ) : null}
      </section>

      {error ? (
        <EmptyState title="Unable to load companies" description={error} actionLabel="Retry" onAction={() => void loadDirectory()} />
      ) : loading ? (
        <div className="jp-analytics__kpi-grid">
          {Array.from({ length: 6 }).map((_, i) => <div key={i} className="jp-analytics__skeleton" />)}
        </div>
      ) : !directory || directory.empty ? (
        <EmptyState
          title="No matching verified companies"
          description="Try clearing your search or filters to browse all verified employers."
          actionLabel="Clear filters"
          onAction={resetFilters}
        />
      ) : viewMode === 'grid' ? (
        <div className="jp-analytics__insights-grid">
          {directory.content.map((c) => (
            <TiltCard key={c.id} className="jp-analytics__kpi-card">
              <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                <div
                  aria-hidden="true"
                  style={{
                    width: 40,
                    height: 40,
                    borderRadius: 11,
                    background: '#1c1c1e',
                    border: '1px solid rgba(255,255,255,0.1)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontWeight: 600,
                    fontSize: '0.9rem',
                    flexShrink: 0,
                  }}
                >
                  {getCompanyInitials(c.name)}
                </div>
                <div style={{ minWidth: 0 }}>
                  <div style={{ fontWeight: 600, fontSize: '0.98rem', color: 'var(--text-primary)' }}>{c.name}</div>
                  <div style={{ fontSize: '0.73rem', color: 'var(--text-muted)' }}>
                    {humanizeLabel(c.industry)} · {c.headquartersLocation ?? 'Location unavailable'}
                  </div>
                </div>
              </div>

              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                <span className="jp-analytics__chip">{c.activeOpenings} opening{c.activeOpenings === 1 ? '' : 's'}</span>
                {c.qualifiedMatches > 0 ? <span className="jp-analytics__chip" style={{ color: '#30D158' }}>{c.qualifiedMatches} qualified</span> : null}
                {c.previouslyApplied ? <span className="jp-analytics__chip" style={{ color: '#6ab6ff' }}>Applied</span> : null}
              </div>

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <span style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
                  Best match: <strong>{formatBestMatchScore(c.bestMatchScore, c.analyzedJobsCount)}</strong>
                </span>
                <Button variant="secondary" size="sm" onClick={() => onSelectCompany(c.id)}>
                  View Company
                </Button>
              </div>
            </TiltCard>
          ))}
        </div>
      ) : (
        <div className="jp-analytics__panel">
          <div className="jp-analytics__table-wrap">
            <table className="jp-analytics__table">
              <thead>
                <tr>
                  <th>Company</th>
                  <th>Industry</th>
                  <th>HQ</th>
                  <th>Openings</th>
                  <th>Qualified</th>
                  <th>Best Match</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {directory.content.map((c) => (
                  <tr key={c.id}>
                    <td style={{ fontWeight: 500 }}>{c.name}</td>
                    <td>{humanizeLabel(c.industry)}</td>
                    <td>{c.headquartersLocation ?? '—'}</td>
                    <td>{c.activeOpenings}</td>
                    <td>{c.qualifiedMatches}</td>
                    <td>{formatBestMatchScore(c.bestMatchScore, c.analyzedJobsCount)}</td>
                    <td>
                      <Button variant="ghost" size="sm" onClick={() => onSelectCompany(c.id)}>View</Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {directory && directory.totalPages > 1 ? (
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
            Page {directory.page + 1} of {directory.totalPages} ({directory.totalElements} companies)
          </span>
          <div style={{ display: 'flex', gap: 8 }}>
            <Button variant="secondary" size="sm" disabled={directory.first} onClick={() => setPage((p) => p - 1)}>Prev</Button>
            <Button variant="secondary" size="sm" disabled={directory.last} onClick={() => setPage((p) => p + 1)}>Next</Button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
