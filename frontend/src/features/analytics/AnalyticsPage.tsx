import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type {
  AnalyticsApplicationsResponse,
  AnalyticsCompaniesResponse,
  AnalyticsInsightsResponse,
  AnalyticsInterviewsResponse,
  AnalyticsOverviewResponse,
  AnalyticsResumesResponse,
  AnalyticsSkillsResponse,
} from '../../api/models';
import { analyticsApi } from '../../api/services';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';
import type { NavRouteId } from '../../types/navigation';
import {
  ActivityCalendarHeatmap,
  AreaTimelineChart,
  MilestoneBars,
  OutcomeDonutChart,
  SkillDemandBars,
  SparklineChart,
} from './AnalyticsCharts';
import {
  RANGE_OPTIONS,
  buildAnalyticsQueryString,
  buildRateCaption,
  createStaleRequestGuard,
  formatDelta,
  formatPercent,
  formatRelativeTimestamp,
  formatScore,
  humanizeLabel,
  type AnalyticsRange,
  type AnalyticsTab,
  type TimelineGranularity,
} from './analyticsUtils';

const TABS: { id: AnalyticsTab; label: string }[] = [
  { id: 'overview', label: 'Overview' },
  { id: 'applications', label: 'Applications' },
  { id: 'interviews', label: 'Interviews' },
  { id: 'resumes', label: 'Resumes' },
  { id: 'skills', label: 'Skills' },
  { id: 'companies', label: 'Companies' },
  { id: 'insights', label: 'Insights' },
];

export interface AnalyticsPageProps {
  onNavigateRoute: (route: NavRouteId) => void;
  onNotify?: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}

interface SectionState<T> {
  data: T | null;
  loading: boolean;
  error: string | null;
}

function emptySection<T>(): SectionState<T> {
  return { data: null, loading: false, error: null };
}

export function AnalyticsPage({ onNavigateRoute }: AnalyticsPageProps) {
  const { user } = useAuth();
  const [activeTab, setActiveTab] = useState<AnalyticsTab>('overview');
  const [showFilters, setShowFilters] = useState(false);

  // Shared global filter state preserved across tabs
  const [range, setRange] = useState<AnalyticsRange>('30d');
  const [customFrom, setCustomFrom] = useState('');
  const [customTo, setCustomTo] = useState('');
  const [company, setCompany] = useState('');
  const [role, setRole] = useState('');
  const [location, setLocation] = useState('');
  const [employmentType, setEmploymentType] = useState('');
  const [workMode, setWorkMode] = useState('');
  const [resumeId, setResumeId] = useState('');

  // Section-specific controls
  const [granularity, setGranularity] = useState<TimelineGranularity>('DAILY');
  const [selectedResumeKeys, setSelectedResumeKeys] = useState<string[]>([]);
  const [companySearch, setCompanySearch] = useState('');
  const [companySort, setCompanySort] = useState('applications');
  const [companyPage, setCompanyPage] = useState(0);
  const [expandedCompany, setExpandedCompany] = useState<string | null>(null);

  // Debounced text filters (300ms) so rapid typing never spams backend endpoints
  const [debouncedCompany, setDebouncedCompany] = useState('');
  const [debouncedRole, setDebouncedRole] = useState('');
  const [debouncedLocation, setDebouncedLocation] = useState('');
  const [debouncedCompanySearch, setDebouncedCompanySearch] = useState('');

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedCompany(company), 300);
    return () => window.clearTimeout(t);
  }, [company]);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedRole(role), 300);
    return () => window.clearTimeout(t);
  }, [role]);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedLocation(location), 300);
    return () => window.clearTimeout(t);
  }, [location]);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedCompanySearch(companySearch), 300);
    return () => window.clearTimeout(t);
  }, [companySearch]);

  // Independent section data states so one failure never breaks the workspace
  const [overview, setOverview] = useState<SectionState<AnalyticsOverviewResponse>>(emptySection);
  const [appsData, setAppsData] = useState<SectionState<AnalyticsApplicationsResponse>>(emptySection);
  const [interviewsData, setInterviewsData] = useState<SectionState<AnalyticsInterviewsResponse>>(emptySection);
  const [resumesData, setResumesData] = useState<SectionState<AnalyticsResumesResponse>>(emptySection);
  const [skillsData, setSkillsData] = useState<SectionState<AnalyticsSkillsResponse>>(emptySection);
  const [companiesData, setCompaniesData] = useState<SectionState<AnalyticsCompaniesResponse>>(emptySection);
  const [insightsData, setInsightsData] = useState<SectionState<AnalyticsInsightsResponse>>(emptySection);

  const guardsRef = useRef({
    overview: createStaleRequestGuard(),
    applications: createStaleRequestGuard(),
    interviews: createStaleRequestGuard(),
    resumes: createStaleRequestGuard(),
    skills: createStaleRequestGuard(),
    companies: createStaleRequestGuard(),
    insights: createStaleRequestGuard(),
  });

  // Reset all cached state on user switch (strict cross-user isolation)
  useEffect(() => {
    Object.values(guardsRef.current).forEach((g) => g.invalidate());
    setOverview(emptySection());
    setAppsData(emptySection());
    setInterviewsData(emptySection());
    setResumesData(emptySection());
    setSkillsData(emptySection());
    setCompaniesData(emptySection());
    setInsightsData(emptySection());
    setSelectedResumeKeys([]);
    setExpandedCompany(null);
    setCompanyPage(0);
  }, [user?.id]);

  const baseFilter = useMemo(
    () => ({
      range,
      from: customFrom,
      to: customTo,
      company: debouncedCompany,
      role: debouncedRole,
      location: debouncedLocation,
      employmentType,
      workMode,
      resumeId,
    }),
    [range, customFrom, customTo, debouncedCompany, debouncedRole, debouncedLocation, employmentType, workMode, resumeId]
  );

  // Reset company pagination whenever any global filter changes
  useEffect(() => {
    setCompanyPage(0);
  }, [baseFilter]);

  const isCustomIncomplete = range === 'custom' && (!customFrom || !customTo);

  const loadSection = useCallback(
    async <T,>(
      key: keyof typeof guardsRef.current,
      fetcher: () => Promise<T>,
      setter: React.Dispatch<React.SetStateAction<SectionState<T>>>
    ) => {
      const token = guardsRef.current[key].next();
      setter((prev) => ({ ...prev, loading: true, error: null }));
      try {
        const result = await fetcher();
        if (!guardsRef.current[key].isLatest(token)) return;
        setter({ data: result, loading: false, error: null });
      } catch (err) {
        if (!guardsRef.current[key].isLatest(token)) return;
        const msg = err instanceof Error ? err.message : 'Unable to load analytics section.';
        setter({ data: null, loading: false, error: msg });
      }
    },
    []
  );

  // Always keep overview loaded for filter options & timezone pill
  useEffect(() => {
    if (isCustomIncomplete) return;
    const qs = buildAnalyticsQueryString(baseFilter);
    void loadSection('overview', () => analyticsApi.overview(qs), setOverview);
  }, [baseFilter, isCustomIncomplete, loadSection]);

  // Lazy load active tab section
  useEffect(() => {
    if (isCustomIncomplete) return;
    if (activeTab === 'applications') {
      const qs = buildAnalyticsQueryString(baseFilter, { granularity });
      void loadSection('applications', () => analyticsApi.applications(qs), setAppsData);
    } else if (activeTab === 'interviews') {
      const qs = buildAnalyticsQueryString(baseFilter);
      void loadSection('interviews', () => analyticsApi.interviews(qs), setInterviewsData);
    } else if (activeTab === 'resumes') {
      const qs = buildAnalyticsQueryString(baseFilter);
      void loadSection('resumes', () => analyticsApi.resumes(qs), setResumesData);
    } else if (activeTab === 'skills') {
      const qs = buildAnalyticsQueryString(baseFilter);
      void loadSection('skills', () => analyticsApi.skills(qs), setSkillsData);
    } else if (activeTab === 'companies') {
      const qs = buildAnalyticsQueryString(baseFilter, {
        q: debouncedCompanySearch.trim() || undefined,
        sortBy: companySort,
        sortDir: companySort === 'company' ? 'asc' : 'desc',
        page: companyPage,
        size: 15,
      });
      void loadSection('companies', () => analyticsApi.companies(qs), setCompaniesData);
    } else if (activeTab === 'insights') {
      const qs = buildAnalyticsQueryString(baseFilter);
      void loadSection('insights', () => analyticsApi.insights(qs), setInsightsData);
    }
  }, [activeTab, baseFilter, granularity, debouncedCompanySearch, companySort, companyPage, isCustomIncomplete, loadSection]);

  const resetFilters = () => {
    setRange('30d');
    setCustomFrom('');
    setCustomTo('');
    setCompany('');
    setRole('');
    setLocation('');
    setEmploymentType('');
    setWorkMode('');
    setResumeId('');
    setCompanySearch('');
    setCompanyPage(0);
  };

  const toggleResumeCompare = (key: string) => {
    setSelectedResumeKeys((prev) => {
      if (prev.includes(key)) return prev.filter((k) => k !== key);
      if (prev.length >= 3) return [...prev.slice(1), key];
      return [...prev, key];
    });
  };

  const filterOptions = overview.data?.availableFilters;
  const activeTimezone = overview.data?.filters.timezone ?? 'Asia/Kolkata';

  const activeFilterCount = [company, role, location, employmentType, workMode, resumeId].filter(Boolean).length;

  return (
    <div className="jp-analytics jp-reveal">
      <div className="jp-analytics__hero">
        <div>
          <h2 className="jp-analytics__title">Career Analytics</h2>
          <p className="jp-analytics__subtitle">
            Evidence-based view of your applications, interview progress, resume versions, and recurring skill gaps.
          </p>
        </div>
        <span className="jp-analytics__tz-pill" title="Inclusive local date boundaries converted safely to UTC">
          TZ: {activeTimezone}
        </span>
      </div>

      {/* Section Navigation */}
      <div className="jp-analytics__tabs" role="tablist" aria-label="Career Analytics sections">
        {TABS.map((t) => (
          <button
            key={t.id}
            type="button"
            role="tab"
            aria-selected={activeTab === t.id}
            className="jp-analytics__tab"
            data-active={activeTab === t.id}
            onClick={() => setActiveTab(t.id)}
          >
            {t.label}
          </button>
        ))}
      </div>

      {/* Shared Global Filters */}
      <section className="jp-analytics__filters" aria-label="Global analytics filters">
        <div className="jp-analytics__filter-row">
          <div className="jp-analytics__range-group" role="group" aria-label="Date range">
            {RANGE_OPTIONS.map((opt) => (
              <button
                key={opt.id}
                type="button"
                className="jp-analytics__range-btn"
                data-active={range === opt.id}
                onClick={() => setRange(opt.id)}
                title={opt.label}
              >
                {opt.shortLabel}
              </button>
            ))}
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <Button variant="secondary" size="sm" onClick={() => setShowFilters((v) => !v)}>
              {showFilters ? 'Hide Filters' : `Filters${activeFilterCount ? ` (${activeFilterCount})` : ''}`}
            </Button>
            {(activeFilterCount > 0 || range !== '30d') ? (
              <Button variant="ghost" size="sm" onClick={resetFilters}>
                Reset
              </Button>
            ) : null}
          </div>
        </div>

        {range === 'custom' ? (
          <div className="jp-analytics__filter-grid">
            <div className="jp-analytics__field">
              <label htmlFor="an-from">From date</label>
              <input
                id="an-from"
                type="date"
                className="jp-analytics__input"
                value={customFrom}
                onChange={(e) => setCustomFrom(e.target.value)}
              />
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="an-to">To date</label>
              <input
                id="an-to"
                type="date"
                className="jp-analytics__input"
                value={customTo}
                onChange={(e) => setCustomTo(e.target.value)}
              />
            </div>
          </div>
        ) : null}

        {showFilters ? (
          <div className="jp-analytics__filter-grid">
            <div className="jp-analytics__field">
              <label htmlFor="an-company">Company</label>
              <input
                id="an-company"
                className="jp-analytics__input"
                placeholder="Any company"
                list="an-companies-list"
                value={company}
                onChange={(e) => setCompany(e.target.value)}
              />
              <datalist id="an-companies-list">
                {filterOptions?.companies.map((c) => (
                  <option key={c} value={c} />
                ))}
              </datalist>
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="an-role">Role</label>
              <input
                id="an-role"
                className="jp-analytics__input"
                placeholder="Any role"
                value={role}
                onChange={(e) => setRole(e.target.value)}
              />
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="an-location">Location</label>
              <input
                id="an-location"
                className="jp-analytics__input"
                placeholder="Any location"
                value={location}
                onChange={(e) => setLocation(e.target.value)}
              />
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="an-emp">Employment Type</label>
              <select id="an-emp" className="jp-analytics__select" value={employmentType} onChange={(e) => setEmploymentType(e.target.value)}>
                <option value="">All types</option>
                {(filterOptions?.employmentTypes ?? ['FULL_TIME', 'INTERNSHIP', 'CONTRACT', 'PART_TIME']).map((et) => (
                  <option key={et} value={et}>{humanizeLabel(et)}</option>
                ))}
              </select>
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="an-mode">Work Mode</label>
              <select id="an-mode" className="jp-analytics__select" value={workMode} onChange={(e) => setWorkMode(e.target.value)}>
                <option value="">All modes</option>
                {(filterOptions?.workModes ?? ['REMOTE', 'HYBRID', 'ONSITE']).map((wm) => (
                  <option key={wm} value={wm}>{humanizeLabel(wm)}</option>
                ))}
              </select>
            </div>
            <div className="jp-analytics__field">
              <label htmlFor="an-resume">Resume Version</label>
              <select id="an-resume" className="jp-analytics__select" value={resumeId} onChange={(e) => setResumeId(e.target.value)}>
                <option value="">All versions</option>
                {filterOptions?.resumes.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.displayName}{r.versionNumber ? ` v${r.versionNumber}` : ''}{r.primary ? ' (Primary)' : ''}
                  </option>
                ))}
              </select>
            </div>
          </div>
        ) : null}
      </section>

      {isCustomIncomplete ? (
        <EmptyState
          title="Select a custom date range"
          description="Choose both a start date and an end date to calculate analytics for your custom period."
        />
      ) : null}

      {/* OVERVIEW TAB */}
      {!isCustomIncomplete && activeTab === 'overview' ? (
        overview.loading && !overview.data ? (
          <div className="jp-analytics__kpi-grid">
            {Array.from({ length: 6 }).map((_, i) => <div key={i} className="jp-analytics__skeleton" />)}
          </div>
        ) : overview.error ? (
          <EmptyState
            title="Unable to load overview analytics"
            description={overview.error}
            actionLabel="Retry"
            onAction={() => {
              const qs = buildAnalyticsQueryString(baseFilter);
              void loadSection('overview', () => analyticsApi.overview(qs), setOverview);
            }}
          />
        ) : overview.data ? (
          <>
            <div className="jp-analytics__kpi-grid">
              {overview.data.kpis.map((kpi) => {
                const isRate = kpi.changeUnit === 'PERCENTAGE_POINTS';
                const isScore = kpi.changeUnit === 'SCORE';
                const displayValue = isRate
                  ? formatPercent(kpi.currentValue, kpi.denominator)
                  : isScore
                  ? formatScore(kpi.currentValue, kpi.denominator)
                  : kpi.currentValue !== null
                  ? String(kpi.currentValue)
                  : '—';
                const delta = formatDelta(kpi.changeValue, kpi.changeUnit, kpi.comparisonAvailable, kpi.comparisonNote);
                const rateCap = isRate ? buildRateCaption(kpi.numerator, kpi.denominator) : '';

                return (
                  <TiltCard key={kpi.key} className="jp-analytics__kpi-card">
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                      <span className="jp-analytics__kpi-label" title={kpi.explanation}>{kpi.label}</span>
                      {kpi.trend.length > 1 ? <SparklineChart points={kpi.trend} /> : null}
                    </div>
                    <div className="jp-analytics__kpi-value">{displayValue}</div>
                    <div className="jp-analytics__kpi-meta">
                      <span className="jp-analytics__delta" data-tone={delta.tone}>
                        {delta.text}
                      </span>
                      {rateCap ? <span>{rateCap}</span> : null}
                      {isScore && kpi.denominator !== null ? <span>n = {kpi.denominator}</span> : null}
                    </div>
                  </TiltCard>
                );
              })}
            </div>

            <div className="jp-analytics__grid-2">
              <div className="jp-analytics__panel">
                <div className="jp-analytics__panel-head">
                  <div>
                    <h3 className="jp-analytics__panel-title">Explicit Application Milestones</h3>
                    <p className="jp-analytics__panel-desc">
                      Independent milestone counts from recorded events. Skipped stages are never inferred.
                    </p>
                  </div>
                  <Button variant="ghost" size="sm" onClick={() => setActiveTab('applications')}>
                    Details
                  </Button>
                </div>
                <MilestoneBars milestones={overview.data.milestones} />
              </div>

              <div className="jp-analytics__panel">
                <div className="jp-analytics__panel-head">
                  <div>
                    <h3 className="jp-analytics__panel-title">Important Next Actions</h3>
                    <p className="jp-analytics__panel-desc">
                      Deterministic observations derived from your recorded history.
                    </p>
                  </div>
                  <Button variant="ghost" size="sm" onClick={() => setActiveTab('insights')}>
                    All Insights
                  </Button>
                </div>
                {overview.data.topInsights.length === 0 ? (
                  <EmptyState
                    title="No action alerts yet"
                    description="Start tracking submitted applications and matched roles to unlock personalized next steps."
                    actionLabel="Discover Jobs"
                    onAction={() => onNavigateRoute('discover')}
                  />
                ) : (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                    {overview.data.topInsights.map((ins) => (
                      <div key={ins.id} className="jp-analytics__insight-card" data-severity={ins.severity}>
                        <div>
                          <div style={{ fontSize: '0.86rem', fontWeight: 600, color: 'var(--text-primary)' }}>{ins.title}</div>
                          <p style={{ margin: '5px 0 0', fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
                            {ins.observation}
                          </p>
                        </div>
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                          <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>{ins.timePeriod}</span>
                          <Button
                            variant="secondary"
                            size="sm"
                            onClick={() => {
                              if (ins.targetRoute === 'skills' || ins.targetRoute === 'resumes' || ins.targetRoute === 'applications') {
                                setActiveTab(ins.targetRoute as AnalyticsTab);
                              } else {
                                onNavigateRoute(ins.targetRoute as NavRouteId);
                              }
                            }}
                          >
                            {ins.suggestedAction}
                          </Button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>

            {overview.data.totalSubmittedAllTime === 0 ? (
              <EmptyState
                title="Your application insights will appear here once you start tracking submitted applications"
                description="Save opportunities, upload a resume, and record submitted applications to see conversion rates and trends."
                actionLabel="Discover Jobs"
                onAction={() => onNavigateRoute('discover')}
              />
            ) : null}
          </>
        ) : null
      ) : null}

      {/* APPLICATIONS TAB */}
      {!isCustomIncomplete && activeTab === 'applications' ? (
        appsData.loading && !appsData.data ? (
          <div className="jp-analytics__skeleton" style={{ height: 260 }} />
        ) : appsData.error ? (
          <EmptyState title="Unable to load application analytics" description={appsData.error} />
        ) : appsData.data ? (
          <>
            <div className="jp-analytics__panel">
              <div className="jp-analytics__panel-head">
                <div>
                  <h3 className="jp-analytics__panel-title">Application Activity Timeline</h3>
                  <p className="jp-analytics__panel-desc">
                    {appsData.data.totalSubmittedInPeriod} submitted in selected period
                    {appsData.data.filters.comparisonAvailable ? ` vs ${appsData.data.totalSubmittedPreviousPeriod} previous period` : ''}.
                  </p>
                </div>
                <div className="jp-analytics__range-group">
                  {(['DAILY', 'WEEKLY', 'MONTHLY'] as TimelineGranularity[]).map((g) => (
                    <button
                      key={g}
                      type="button"
                      className="jp-analytics__range-btn"
                      data-active={granularity === g}
                      onClick={() => setGranularity(g)}
                    >
                      {humanizeLabel(g)}
                    </button>
                  ))}
                </div>
              </div>
              <AreaTimelineChart
                buckets={appsData.data.timeline}
                showPrevious={appsData.data.filters.comparisonAvailable}
              />
            </div>

            <div className="jp-analytics__grid-2">
              <div className="jp-analytics__panel">
                <div className="jp-analytics__panel-head">
                  <div>
                    <h3 className="jp-analytics__panel-title">Explicit Milestones</h3>
                    <p className="jp-analytics__panel-desc">
                      Non-sequential milestone counts from explicit event evidence.
                    </p>
                  </div>
                </div>
                <MilestoneBars milestones={appsData.data.milestones} />
              </div>

              <div className="jp-analytics__panel">
                <div className="jp-analytics__panel-head">
                  <div>
                    <h3 className="jp-analytics__panel-title">Application Outcomes</h3>
                    <p className="jp-analytics__panel-desc">Current outcome of applications submitted in this period.</p>
                  </div>
                </div>
                <OutcomeDonutChart
                  centerLabel="Submitted"
                  slices={[
                    { label: 'Pending / Active', value: appsData.data.outcomes.pendingActive, color: '#0A84FF' },
                    { label: 'Offer Accepted', value: appsData.data.outcomes.offerAccepted, color: '#30D158' },
                    { label: 'Offer Declined', value: appsData.data.outcomes.offerDeclined, color: '#FF9F0A' },
                    { label: 'Rejected', value: appsData.data.outcomes.rejected, color: '#FF453A' },
                    { label: 'Withdrawn', value: appsData.data.outcomes.withdrawn, color: '#8E8E93' },
                  ]}
                />
              </div>
            </div>

            <div className="jp-analytics__panel">
              <div className="jp-analytics__panel-head">
                <div>
                  <h3 className="jp-analytics__panel-title">Submission Consistency Calendar</h3>
                  <p className="jp-analytics__panel-desc">Real daily submission activity over the last 26 weeks. Click or focus any cell for exact count.</p>
                </div>
              </div>
              <ActivityCalendarHeatmap days={appsData.data.activityCalendar} />
            </div>

            <div className="jp-analytics__panel">
              <h3 className="jp-analytics__panel-title">Current Status Distribution</h3>
              <div className="jp-analytics__table-wrap">
                <table className="jp-analytics__table">
                  <thead>
                    <tr>
                      <th>Status</th>
                      <th>Applications</th>
                    </tr>
                  </thead>
                  <tbody>
                    {appsData.data.statusDistribution.filter((s) => s.count > 0).map((s) => (
                      <tr key={s.status}>
                        <td>{s.label}</td>
                        <td>{s.count}</td>
                      </tr>
                    ))}
                    {appsData.data.statusDistribution.every((s) => s.count === 0) ? (
                      <tr><td colSpan={2} style={{ color: 'var(--text-muted)' }}>No applications match the active filters.</td></tr>
                    ) : null}
                  </tbody>
                </table>
              </div>
            </div>

            <div className="jp-analytics__methodology">{appsData.data.methodologyNote}</div>
          </>
        ) : null
      ) : null}

      {/* INTERVIEWS TAB */}
      {!isCustomIncomplete && activeTab === 'interviews' ? (
        interviewsData.loading && !interviewsData.data ? (
          <div className="jp-analytics__skeleton" style={{ height: 260 }} />
        ) : interviewsData.error ? (
          <EmptyState title="Unable to load interview analytics" description={interviewsData.error} />
        ) : interviewsData.data ? (
          <>
            <div className="jp-analytics__kpi-grid">
              {[
                { label: 'Total Rounds Recorded', val: interviewsData.data.totalRounds },
                { label: 'Upcoming Interviews', val: interviewsData.data.upcomingInterviews },
                { label: 'Completed Rounds', val: interviewsData.data.completedRounds },
                { label: 'Assessments Pending', val: interviewsData.data.assessmentsPending },
                { label: 'Assessments Completed', val: interviewsData.data.assessmentsCompleted },
                { label: 'Past Awaiting Update', val: interviewsData.data.pastAwaitingUpdate },
              ].map((item) => (
                <div key={item.label} className="jp-analytics__kpi-card">
                  <span className="jp-analytics__kpi-label">{item.label}</span>
                  <span className="jp-analytics__kpi-value">{item.val}</span>
                </div>
              ))}
            </div>

            <div className="jp-analytics__grid-2">
              <div className="jp-analytics__panel">
                <h3 className="jp-analytics__panel-title">Stage Timing Evidence</h3>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 14 }}>
                  <div className="jp-analytics__compare-card">
                    <span className="jp-analytics__kpi-label">Median Submission → First Interview</span>
                    <span className="jp-analytics__kpi-value">
                      {interviewsData.data.medianDaysToFirstInterview !== null ? `${interviewsData.data.medianDaysToFirstInterview}d` : '—'}
                    </span>
                    <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                      {interviewsData.data.submissionToInterviewSamples} sample{interviewsData.data.submissionToInterviewSamples === 1 ? '' : 's'}
                    </span>
                  </div>
                  <div className="jp-analytics__compare-card">
                    <span className="jp-analytics__kpi-label">Median First Interview → Offer</span>
                    <span className="jp-analytics__kpi-value">
                      {interviewsData.data.medianDaysInterviewToOffer !== null ? `${interviewsData.data.medianDaysInterviewToOffer}d` : '—'}
                    </span>
                    <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                      {interviewsData.data.interviewToOfferSamples} sample{interviewsData.data.interviewToOfferSamples === 1 ? '' : 's'}
                    </span>
                  </div>
                </div>
              </div>

              <div className="jp-analytics__panel">
                <h3 className="jp-analytics__panel-title">Round Outcomes Breakdown</h3>
                <OutcomeDonutChart
                  centerLabel="Rounds"
                  slices={[
                    { label: 'Scheduled / Active', value: interviewsData.data.scheduledRounds, color: '#0A84FF' },
                    { label: 'Completed', value: interviewsData.data.completedRounds, color: '#30D158' },
                    { label: 'Cancelled', value: interviewsData.data.cancelledRounds, color: '#FF453A' },
                  ]}
                />
              </div>
            </div>

            <div className="jp-analytics__panel">
              <h3 className="jp-analytics__panel-title">Performance by Round Type</h3>
              <div className="jp-analytics__table-wrap">
                <table className="jp-analytics__table">
                  <thead>
                    <tr>
                      <th>Round Type</th>
                      <th>Total</th>
                      <th>Scheduled</th>
                      <th>Completed</th>
                      <th>Passed</th>
                      <th>Failed</th>
                      <th>Cancelled</th>
                      <th>Awaiting Update</th>
                    </tr>
                  </thead>
                  <tbody>
                    {interviewsData.data.byRoundType.map((rt) => (
                      <tr key={rt.roundType}>
                        <td style={{ fontWeight: 500 }}>{rt.label}</td>
                        <td>{rt.total}</td>
                        <td>{rt.scheduled}</td>
                        <td>{rt.completed}</td>
                        <td style={{ color: rt.passed > 0 ? '#30D158' : undefined }}>{rt.passed}</td>
                        <td style={{ color: rt.failed > 0 ? '#FF453A' : undefined }}>{rt.failed}</td>
                        <td>{rt.cancelled}</td>
                        <td style={{ color: rt.pastAwaitingUpdate > 0 ? '#FF9F0A' : undefined }}>{rt.pastAwaitingUpdate}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {interviewsData.data.recentFeedback.length > 0 ? (
              <div className="jp-analytics__panel">
                <h3 className="jp-analytics__panel-title">Recent Recorded Feedback</h3>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                  {interviewsData.data.recentFeedback.map((fb) => (
                    <div key={fb.roundId} className="jp-analytics__compare-card">
                      <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 6 }}>
                        <strong>{fb.companyName} — {fb.jobTitle}</strong>
                        <span className="jp-analytics__chip">{humanizeLabel(fb.roundType)} · {humanizeLabel(fb.status)}</span>
                      </div>
                      <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>{fb.feedback}</p>
                    </div>
                  ))}
                </div>
              </div>
            ) : null}

            <div className="jp-analytics__methodology">{interviewsData.data.methodologyNote}</div>
          </>
        ) : null
      ) : null}

      {/* RESUMES TAB */}
      {!isCustomIncomplete && activeTab === 'resumes' ? (
        resumesData.loading && !resumesData.data ? (
          <div className="jp-analytics__skeleton" style={{ height: 240 }} />
        ) : resumesData.error ? (
          <EmptyState title="Unable to load resume analytics" description={resumesData.error} />
        ) : resumesData.data ? (
          <>
            <div className="jp-analytics__panel">
              <div className="jp-analytics__panel-head">
                <div>
                  <h3 className="jp-analytics__panel-title">Resume Version Performance</h3>
                  <p className="jp-analytics__panel-desc">
                    Select 2 or 3 resume versions below to compare side by side. Historical snapshots are preserved even after deletion.
                  </p>
                </div>
                <Button variant="secondary" size="sm" onClick={() => onNavigateRoute('resumes')}>
                  Open Resume Manager
                </Button>
              </div>

              <div className="jp-analytics__table-wrap">
                <table className="jp-analytics__table">
                  <thead>
                    <tr>
                      <th>Compare</th>
                      <th>Resume Version</th>
                      <th>Submitted</th>
                      <th>Shortlists</th>
                      <th>Interviews</th>
                      <th>Offers</th>
                      <th>Int. Rate</th>
                      <th>Avg Snapshot Score</th>
                    </tr>
                  </thead>
                  <tbody>
                    {resumesData.data.versions.map((rv) => (
                      <tr key={rv.key}>
                        <td>
                          <input
                            type="checkbox"
                            aria-label={`Select ${rv.displayName} for comparison`}
                            checked={selectedResumeKeys.includes(rv.key)}
                            onChange={() => toggleResumeCompare(rv.key)}
                          />
                        </td>
                        <td>
                          <div style={{ fontWeight: 500 }}>{rv.displayName}{rv.versionNumber ? ` · v${rv.versionNumber}` : ''}</div>
                          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginTop: 4 }}>
                            {rv.primary ? <span className="jp-analytics__chip">Primary</span> : null}
                            {rv.deleted ? <span className="jp-analytics__chip">Deleted</span> : null}
                            {rv.unattributed ? <span className="jp-analytics__chip">Not recorded</span> : null}
                          </div>
                          {rv.lowSampleWarning && rv.sampleWarningMessage ? (
                            <div className="jp-analytics__warning-banner" style={{ marginTop: 6 }}>
                              {rv.sampleWarningMessage}
                            </div>
                          ) : null}
                        </td>
                        <td>{rv.applicationsSubmitted}</td>
                        <td>{rv.shortlists}</td>
                        <td>{rv.interviewsReached}</td>
                        <td>{rv.offersReceived}</td>
                        <td>{formatPercent(rv.interviewRate, rv.applicationsSubmitted)}</td>
                        <td>
                          {formatScore(rv.averageMatchScore, rv.scoreSampleCount)}
                          {rv.scoreSampleCount > 0 ? <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>n = {rv.scoreSampleCount}</div> : null}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {selectedResumeKeys.length >= 2 ? (
              <div className="jp-analytics__panel">
                <h3 className="jp-analytics__panel-title">Side-by-Side Comparison ({selectedResumeKeys.length})</h3>
                <div className="jp-analytics__compare-grid">
                  {resumesData.data.versions
                    .filter((v) => selectedResumeKeys.includes(v.key))
                    .map((v) => (
                      <div key={v.key} className="jp-analytics__compare-card">
                        <strong>{v.displayName}{v.versionNumber ? ` v${v.versionNumber}` : ''}</strong>
                        <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)', display: 'flex', flexDirection: 'column', gap: 4 }}>
                          <span>Submitted: {v.applicationsSubmitted}</span>
                          <span>Interviews: {v.interviewsReached} ({formatPercent(v.interviewRate, v.applicationsSubmitted)})</span>
                          <span>Offers: {v.offersReceived} ({formatPercent(v.offerRate, v.applicationsSubmitted)})</span>
                          <span>Avg Score: {formatScore(v.averageMatchScore, v.scoreSampleCount)}</span>
                        </div>
                        {v.lowSampleWarning ? <span className="jp-analytics__chip" style={{ color: '#ffd089' }}>Small sample</span> : null}
                      </div>
                    ))}
                </div>
              </div>
            ) : null}

            <div className="jp-analytics__methodology">{resumesData.data.methodologyNote}</div>
          </>
        ) : null
      ) : null}

      {/* SKILLS TAB */}
      {!isCustomIncomplete && activeTab === 'skills' ? (
        skillsData.loading && !skillsData.data ? (
          <div className="jp-analytics__skeleton" style={{ height: 260 }} />
        ) : skillsData.error ? (
          <EmptyState title="Unable to load skill intelligence" description={skillsData.error} />
        ) : skillsData.data ? (
          <>
            <div className="jp-analytics__kpi-grid">
              <div className="jp-analytics__kpi-card">
                <span className="jp-analytics__kpi-label">Analyzed Opportunities</span>
                <span className="jp-analytics__kpi-value">{skillsData.data.analyzedJobsCount}</span>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Provenance: Current matches</span>
              </div>
              <div className="jp-analytics__kpi-card">
                <span className="jp-analytics__kpi-label">Required Skill Coverage</span>
                <span className="jp-analytics__kpi-value">
                  {formatPercent(skillsData.data.overallRequiredSkillCoverage, skillsData.data.totalRequiredMentions)}
                </span>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                  {skillsData.data.matchedRequiredMentions} of {skillsData.data.totalRequiredMentions} required mentions
                </span>
              </div>
              <div className="jp-analytics__kpi-card">
                <span className="jp-analytics__kpi-label">Resume Evidence</span>
                <span className="jp-analytics__kpi-value" style={{ fontSize: '1.2rem' }}>
                  {skillsData.data.hasResumeEvidence ? 'Included' : 'Profile Only'}
                </span>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Never auto-adds profile skills</span>
              </div>
            </div>

            {skillsData.data.analyzedJobsCount === 0 ? (
              <EmptyState
                title="No analyzed job matches yet"
                description="Run matching on discovered jobs so JobPilot can identify recurring required skills and evidence gaps."
                actionLabel="View Recommended Jobs"
                onAction={() => onNavigateRoute('recommended')}
              />
            ) : (
              <>
                <div className="jp-analytics__grid-2">
                  <div className="jp-analytics__panel">
                    <h3 className="jp-analytics__panel-title">Most Frequently Requested Skills</h3>
                    <SkillDemandBars items={skillsData.data.mostRequestedSkills} />
                  </div>
                  <div className="jp-analytics__panel">
                    <h3 className="jp-analytics__panel-title">Most Frequently Missing Required Skills</h3>
                    <SkillDemandBars items={skillsData.data.missingRequiredSkills} />
                  </div>
                </div>

                <div className="jp-analytics__panel">
                  <div className="jp-analytics__panel-head">
                    <div>
                      <h3 className="jp-analytics__panel-title">Personalized Skill Improvement Priorities</h3>
                      <p className="jp-analytics__panel-desc">
                        Ranked transparently by frequency, required vs preferred status, company breadth, and missing evidence.
                      </p>
                    </div>
                    <Button variant="secondary" size="sm" onClick={() => onNavigateRoute('resumes')}>
                      Open Resume Improvements
                    </Button>
                  </div>

                  {skillsData.data.improvementPriorities.length === 0 ? (
                    <p style={{ fontSize: '0.82rem', color: 'var(--text-muted)', margin: 0 }}>
                      No missing skill evidence detected across your currently analyzed jobs.
                    </p>
                  ) : (
                    <div className="jp-analytics__insights-grid">
                      {skillsData.data.improvementPriorities.map((p) => (
                        <div key={p.skillKey} className="jp-analytics__compare-card">
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                            <strong>{p.skillName}</strong>
                            <span className="jp-analytics__chip">Priority {p.priorityScore}</span>
                          </div>
                          <p style={{ margin: 0, fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.45 }}>
                            {p.rationale}
                          </p>
                          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                            {p.companies.slice(0, 4).map((c) => <span key={c} className="jp-analytics__chip">{c}</span>)}
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </>
            )}

            <div className="jp-analytics__methodology">{skillsData.data.methodologyNote}</div>
          </>
        ) : null
      ) : null}

      {/* COMPANIES TAB */}
      {!isCustomIncomplete && activeTab === 'companies' ? (
        companiesData.loading && !companiesData.data ? (
          <div className="jp-analytics__skeleton" style={{ height: 260 }} />
        ) : companiesData.error ? (
          <EmptyState title="Unable to load company insights" description={companiesData.error} />
        ) : companiesData.data ? (
          <>
            <div className="jp-analytics__panel">
              <div className="jp-analytics__panel-head">
                <div>
                  <h3 className="jp-analytics__panel-title">Personal Company Application History</h3>
                  <p className="jp-analytics__panel-desc">{companiesData.data.totalCompanies} companies in your history for this period.</p>
                </div>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                  <input
                    className="jp-analytics__input"
                    placeholder="Search company…"
                    value={companySearch}
                    onChange={(e) => {
                      setCompanySearch(e.target.value);
                      setCompanyPage(0);
                    }}
                  />
                  <select className="jp-analytics__select" value={companySort} onChange={(e) => setCompanySort(e.target.value)}>
                    <option value="applications">Sort: Applications</option>
                    <option value="interviews">Sort: Interviews</option>
                    <option value="offers">Sort: Offers</option>
                    <option value="score">Sort: Avg Score</option>
                    <option value="recent">Sort: Last Activity</option>
                    <option value="company">Sort: Name</option>
                  </select>
                </div>
              </div>

              <div className="jp-analytics__table-wrap">
                <table className="jp-analytics__table">
                  <thead>
                    <tr>
                      <th>Company</th>
                      <th>Apps</th>
                      <th>Submitted</th>
                      <th>Shortlists</th>
                      <th>Interviews</th>
                      <th>Offers</th>
                      <th>Avg Score</th>
                      <th>Last Activity</th>
                      <th>Details</th>
                    </tr>
                  </thead>
                  <tbody>
                    {companiesData.data.companies.length === 0 ? (
                      <tr><td colSpan={9} style={{ color: 'var(--text-muted)' }}>No companies found for this period and filter.</td></tr>
                    ) : companiesData.data.companies.map((c) => {
                      const isExp = expandedCompany === c.companyName;
                      return (
                        <tr key={c.companyName}>
                          <td style={{ fontWeight: 500 }}>
                            {c.companyName}
                            {isExp ? (
                              <div style={{ marginTop: 10, display: 'flex', flexDirection: 'column', gap: 6 }}>
                                {c.applications.map((app) => (
                                  <div key={app.applicationId} style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', padding: '6px 8px', background: '#0c0c0d', borderRadius: 8 }}>
                                    <strong>{app.jobTitle}</strong> · {humanizeLabel(app.status)}
                                    {app.snapshotMatchScore !== null ? ` · ${app.snapshotMatchScore}%` : ''}
                                    {app.snapshotResumeName ? ` · ${app.snapshotResumeName}` : ''}
                                  </div>
                                ))}
                              </div>
                            ) : null}
                          </td>
                          <td>{c.applicationsCount}</td>
                          <td>{c.submittedCount}</td>
                          <td>{c.shortlistsCount}</td>
                          <td>{c.interviewsCount}</td>
                          <td>{c.offersCount}</td>
                          <td>{formatScore(c.averageMatchScore, c.scoreSampleCount)}</td>
                          <td>{formatRelativeTimestamp(c.lastInteractionAt)}</td>
                          <td>
                            <Button variant="ghost" size="sm" onClick={() => setExpandedCompany(isExp ? null : c.companyName)}>
                              {isExp ? 'Hide' : 'Drill-down'}
                            </Button>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>

              {companiesData.data.totalPages > 1 ? (
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
                    Page {companiesData.data.page + 1} of {companiesData.data.totalPages}
                  </span>
                  <div style={{ display: 'flex', gap: 8 }}>
                    <Button variant="secondary" size="sm" disabled={companyPage <= 0} onClick={() => setCompanyPage((p) => p - 1)}>Prev</Button>
                    <Button variant="secondary" size="sm" disabled={companyPage + 1 >= companiesData.data.totalPages} onClick={() => setCompanyPage((p) => p + 1)}>Next</Button>
                  </div>
                </div>
              ) : null}
            </div>

            <div className="jp-analytics__methodology">{companiesData.data.methodologyNote}</div>
          </>
        ) : null
      ) : null}

      {/* INSIGHTS TAB */}
      {!isCustomIncomplete && activeTab === 'insights' ? (
        insightsData.loading && !insightsData.data ? (
          <div className="jp-analytics__skeleton" style={{ height: 220 }} />
        ) : insightsData.error ? (
          <EmptyState title="Unable to load career insights" description={insightsData.error} />
        ) : insightsData.data ? (
          <>
            <div className="jp-analytics__insights-grid">
              {insightsData.data.insights.map((ins) => (
                <div key={ins.id} className="jp-analytics__insight-card" data-severity={ins.severity}>
                  <div>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                      <span className="jp-analytics__chip">{humanizeLabel(ins.category)}</span>
                      <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>{ins.timePeriod}</span>
                    </div>
                    <h4 style={{ margin: 0, fontSize: '0.94rem', color: 'var(--text-primary)' }}>{ins.title}</h4>
                    <p style={{ margin: '8px 0 0', fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
                      {ins.observation}
                    </p>
                    <p style={{ margin: '8px 0 0', fontSize: '0.73rem', color: 'var(--text-muted)' }}>
                      Evidence: {ins.evidence}{ins.sampleSize !== null ? ` (n = ${ins.sampleSize})` : ''}
                    </p>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => {
                        if (ins.targetRoute === 'skills' || ins.targetRoute === 'resumes' || ins.targetRoute === 'applications') {
                          setActiveTab(ins.targetRoute as AnalyticsTab);
                        } else {
                          onNavigateRoute(ins.targetRoute as NavRouteId);
                        }
                      }}
                    >
                      {ins.suggestedAction}
                    </Button>
                  </div>
                </div>
              ))}
            </div>
            <div className="jp-analytics__methodology">{insightsData.data.methodologyNote}</div>
          </>
        ) : null
      ) : null}
    </div>
  );
}
