import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type {
  ApplicationEventItem,
  ApplicationItem,
  ApplicationStatisticsResponse,
  ApplicationStatus,
  InterviewRoundItem,
  OfferItem,
  RecruiterItem,
} from '../../api/models';
import { applicationsApi } from '../../api/services';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, CloseIcon, SearchIcon } from '../../components/ui/Icons';
import { Modal } from '../../components/ui/Overlays';
import { Badge, EmptyState, ErrorState, Pagination, SegmentedControl, Skeleton } from '../../components/ui/Primitives';
import { MarkAsAppliedModal, type MarkAsAppliedFormValues } from './MarkAsAppliedModal';

type PresentationMode = 'board' | 'list';

const STATUS_LABELS: Record<ApplicationStatus, string> = {
  PENDING_APPROVAL: 'Pending approval',
  APPROVED: 'Approved',
  SKIPPED: 'Skipped',
  SUBMITTED: 'Submitted',
  UNDER_REVIEW: 'Under review',
  SHORTLISTED: 'Shortlisted',
  ASSESSMENT: 'Assessment',
  INTERVIEW: 'Interview',
  OFFER: 'Offer',
  OFFER_ACCEPTED: 'Offer accepted',
  OFFER_DECLINED: 'Offer declined',
  REJECTED: 'Rejected',
  WITHDRAWN: 'Withdrawn',
};

const STATUS_TONE: Record<ApplicationStatus, 'positive' | 'warning' | 'negative' | 'accent' | 'neutral'> = {
  PENDING_APPROVAL: 'neutral',
  APPROVED: 'accent',
  SKIPPED: 'neutral',
  SUBMITTED: 'accent',
  UNDER_REVIEW: 'accent',
  SHORTLISTED: 'positive',
  ASSESSMENT: 'warning',
  INTERVIEW: 'positive',
  OFFER: 'positive',
  OFFER_ACCEPTED: 'positive',
  OFFER_DECLINED: 'neutral',
  REJECTED: 'negative',
  WITHDRAWN: 'neutral',
};

const BOARD_GROUPS: { id: string; label: string; statuses: ApplicationStatus[] }[] = [
  { id: 'preparing', label: 'Preparing', statuses: ['PENDING_APPROVAL', 'APPROVED', 'SKIPPED'] },
  { id: 'applied', label: 'Applied', statuses: ['SUBMITTED'] },
  { id: 'screening', label: 'Screening', statuses: ['UNDER_REVIEW', 'SHORTLISTED'] },
  { id: 'assessment', label: 'Assessment', statuses: ['ASSESSMENT'] },
  { id: 'interview', label: 'Interview', statuses: ['INTERVIEW'] },
  { id: 'offer', label: 'Offer', statuses: ['OFFER', 'OFFER_ACCEPTED'] },
  { id: 'closed', label: 'Closed', statuses: ['OFFER_DECLINED', 'REJECTED', 'WITHDRAWN'] },
];

// Mirrors backend ApplicationLifecyclePolicy
const ALLOWED_TRANSITIONS: Record<ApplicationStatus, ApplicationStatus[]> = {
  PENDING_APPROVAL: ['APPROVED', 'SKIPPED', 'SUBMITTED', 'WITHDRAWN'],
  APPROVED: ['SUBMITTED', 'SKIPPED', 'WITHDRAWN'],
  SKIPPED: ['PENDING_APPROVAL', 'APPROVED', 'SUBMITTED'],
  SUBMITTED: ['UNDER_REVIEW', 'SHORTLISTED', 'ASSESSMENT', 'INTERVIEW', 'OFFER', 'REJECTED', 'WITHDRAWN'],
  UNDER_REVIEW: ['SHORTLISTED', 'ASSESSMENT', 'INTERVIEW', 'OFFER', 'REJECTED', 'WITHDRAWN'],
  SHORTLISTED: ['ASSESSMENT', 'INTERVIEW', 'OFFER', 'REJECTED', 'WITHDRAWN'],
  ASSESSMENT: ['SHORTLISTED', 'INTERVIEW', 'OFFER', 'REJECTED', 'WITHDRAWN'],
  INTERVIEW: ['ASSESSMENT', 'OFFER', 'REJECTED', 'WITHDRAWN'],
  OFFER: ['OFFER_ACCEPTED', 'OFFER_DECLINED', 'REJECTED', 'WITHDRAWN'],
  OFFER_ACCEPTED: ['WITHDRAWN'],
  OFFER_DECLINED: [],
  REJECTED: [],
  WITHDRAWN: [],
};

const SIGNIFICANT_CONFIRM_STATUSES = new Set<ApplicationStatus>(['WITHDRAWN', 'REJECTED', 'OFFER_DECLINED']);

function formatDate(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
}

function formatDateTime(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleString(undefined, { month: 'short', day: 'numeric', year: 'numeric', hour: 'numeric', minute: '2-digit' });
}

function formatFollowUpIndicator(dateStr?: string | null): { label: string; tone: 'negative' | 'warning' | 'neutral' } | null {
  if (!dateStr) return null;
  const target = new Date(`${dateStr}T00:00:00`);
  if (Number.isNaN(target.getTime())) return null;
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const diffDays = Math.round((target.getTime() - today.getTime()) / 86_400_000);
  if (diffDays < 0) return { label: `Overdue by ${Math.abs(diffDays)}d`, tone: 'negative' };
  if (diffDays === 0) return { label: 'Today', tone: 'warning' };
  if (diffDays === 1) return { label: 'Tomorrow', tone: 'warning' };
  return { label: `In ${diffDays} days`, tone: 'neutral' };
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

export function ApplicationsPage({
  onNavigateSaved,
  onNavigateDiscover,
  onNotify,
}: {
  onNavigateSaved: () => void;
  onNavigateDiscover: () => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const [mode, setMode] = useState<PresentationMode>('board');
  const [companyQuery, setCompanyQuery] = useState('');
  const [debouncedCompany, setDebouncedCompany] = useState('');
  const [statusFilter, setStatusFilter] = useState<ApplicationStatus | ''>('');
  const [locationFilter, setLocationFilter] = useState('');
  const [hasFollowUpOnly, setHasFollowUpOnly] = useState(false);
  const [hasInterviewsOnly, setHasInterviewsOnly] = useState(false);
  const [sort, setSort] = useState('updatedAt,desc');
  const [showFilters, setShowFilters] = useState(false);
  const [page, setPage] = useState(0);

  const [stats, setStats] = useState<ApplicationStatisticsResponse | null>(null);
  const [apps, setApps] = useState<ApplicationItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedApp, setSelectedApp] = useState<ApplicationItem | null>(null);
  const [history, setHistory] = useState<ApplicationEventItem[]>([]);
  const [interviews, setInterviews] = useState<InterviewRoundItem[]>([]);
  const [recruiter, setRecruiter] = useState<RecruiterItem | null>(null);
  const [offer, setOffer] = useState<OfferItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [notesDraft, setNotesDraft] = useState('');
  const [followUpDraft, setFollowUpDraft] = useState('');
  const [savingMeta, setSavingMeta] = useState(false);

  const [applyTarget, setApplyTarget] = useState<ApplicationItem | null>(null);
  const [applySubmitting, setApplySubmitting] = useState(false);
  const [applyError, setApplyError] = useState<string | null>(null);

  const [confirmTransition, setConfirmTransition] = useState<{
    app: ApplicationItem;
    toStatus: ApplicationStatus;
    correction: boolean;
  } | null>(null);
  const [transitionComment, setTransitionComment] = useState('');
  const [transitionBusy, setTransitionBusy] = useState(false);

  const reqSeq = useRef(0);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedCompany(companyQuery);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(t);
  }, [companyQuery]);

  const loadStats = useCallback(async () => {
    try {
      const s = await applicationsApi.statistics();
      setStats(s);
    } catch {
      // Non-fatal
    }
  }, []);

  const loadApps = useCallback(async () => {
    const seq = ++reqSeq.current;
    setLoading(true);
    setError(null);
    try {
      const res = await applicationsApi.list({
        company: debouncedCompany || undefined,
        status: statusFilter || undefined,
        location: locationFilter || undefined,
        hasPendingFollowUp: hasFollowUpOnly || undefined,
        hasUpcomingInterviews: hasInterviewsOnly || undefined,
        sort,
        page: mode === 'board' ? 0 : page,
        size: mode === 'board' ? 100 : 15,
      });
      if (seq !== reqSeq.current) return;
      setApps(res.content ?? []);
      setTotalElements(res.totalElements ?? 0);
      setTotalPages(Math.max(1, res.totalPages ?? 1));
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load applications.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [mode, debouncedCompany, statusFilter, locationFilter, hasFollowUpOnly, hasInterviewsOnly, sort, page]);

  useEffect(() => {
    void loadStats();
  }, [loadStats]);

  useEffect(() => {
    void loadApps();
  }, [loadApps]);

  useEffect(() => {
    if (!selectedApp) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !confirmTransition && !applyTarget) setSelectedApp(null);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [selectedApp, confirmTransition, applyTarget]);

  const openDetail = async (app: ApplicationItem) => {
    setSelectedApp(app);
    setNotesDraft(app.notes ?? '');
    setFollowUpDraft(app.followUpDate ?? '');
    setHistory([]);
    setInterviews([]);
    setRecruiter(null);
    setOffer(null);
    setDetailLoading(true);
    try {
      const [h, iv] = await Promise.all([
        applicationsApi.history(app.id).catch(() => []),
        applicationsApi.interviews(app.id).catch(() => []),
      ]);
      setHistory(h);
      setInterviews(iv);
      applicationsApi.recruiter(app.id).then(setRecruiter).catch(() => setRecruiter(null));
      applicationsApi.offer(app.id).then(setOffer).catch(() => setOffer(null));
    } finally {
      setDetailLoading(false);
    }
  };

  const handleSaveMetadata = async () => {
    if (!selectedApp || savingMeta) return;
    setSavingMeta(true);
    try {
      const updated = await applicationsApi.update(selectedApp.id, {
        notes: notesDraft.trim() || null,
        followUpDate: followUpDraft || null,
      });
      setSelectedApp(updated);
      setApps((prev) => prev.map((a) => (a.id === updated.id ? updated : a)));
      onNotify('Application updated.', 'positive');
      void loadStats();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to save changes.', 'negative');
    } finally {
      setSavingMeta(false);
    }
  };

  const executeStatusTransition = async (app: ApplicationItem, toStatus: ApplicationStatus, comment?: string, correction = false) => {
    setTransitionBusy(true);
    try {
      const updated = await applicationsApi.updateStatus(app.id, {
        status: toStatus,
        comment: comment?.trim() || null,
        correction,
      });
      setApps((prev) => prev.map((a) => (a.id === updated.id ? updated : a)));
      if (selectedApp?.id === updated.id) {
        setSelectedApp(updated);
        applicationsApi.history(updated.id).then(setHistory).catch(() => {});
      }
      setConfirmTransition(null);
      setTransitionComment('');
      onNotify(`Status updated to ${STATUS_LABELS[toStatus]}.`, 'positive');
      void loadStats();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Status transition rejected.', 'negative');
      void loadApps();
    } finally {
      setTransitionBusy(false);
    }
  };

  const requestStatusChange = (app: ApplicationItem, toStatus: ApplicationStatus) => {
    if (toStatus === 'SUBMITTED') {
      setApplyError(null);
      setApplyTarget(app);
      return;
    }
    if (SIGNIFICANT_CONFIRM_STATUSES.has(toStatus)) {
      setTransitionComment('');
      setConfirmTransition({ app, toStatus, correction: false });
      return;
    }
    void executeStatusTransition(app, toStatus);
  };

  const handleConfirmApplied = async (values: MarkAsAppliedFormValues) => {
    if (!applyTarget || applySubmitting) return;
    setApplySubmitting(true);
    setApplyError(null);
    try {
      const updated = await applicationsApi.markApplied(applyTarget.id, values);
      setApps((prev) => prev.map((a) => (a.id === updated.id ? updated : a)));
      if (selectedApp?.id === updated.id) {
        setSelectedApp(updated);
        applicationsApi.history(updated.id).then(setHistory).catch(() => {});
      }
      setApplyTarget(null);
      onNotify('Application marked as submitted.', 'positive');
      void loadStats();
    } catch (err) {
      setApplyError(err instanceof ApiError ? err.message : 'Could not confirm application.');
    } finally {
      setApplySubmitting(false);
    }
  };

  const groupedBoard = useMemo(() => {
    const map: Record<string, ApplicationItem[]> = {};
    for (const g of BOARD_GROUPS) map[g.id] = [];
    for (const app of apps) {
      const group = BOARD_GROUPS.find((g) => g.statuses.includes(app.status)) ?? BOARD_GROUPS[0]!;
      map[group.id]!.push(app);
    }
    return map;
  }, [apps]);

  const inProgressCount = stats
    ? stats.underReview + stats.shortlisted + stats.assessmentsPending + stats.interviewsScheduled
    : null;

  return (
    <div className="jp-reveal">
      <div className="jp-hero-row" style={{ marginBottom: 20, gap: 16 }}>
        <div>
          <h2 className="jp-page-title">Applications</h2>
          <p className="jp-page-subtitle">
            Track your external submissions, historical resume snapshots, follow-ups, and hiring milestones.
          </p>
        </div>
        <div className="jp-row" style={{ gap: 10, flexWrap: 'wrap' }}>
          <SegmentedControl
            label="Application view mode"
            value={mode}
            onChange={(next) => {
              setMode(next);
              setPage(0);
            }}
            options={[
              { value: 'board', label: 'Board' },
              { value: 'list', label: 'List' },
            ]}
          />
          <Button variant="secondary" size="sm" onClick={onNavigateSaved}>
            From Saved Jobs
          </Button>
        </div>
      </div>

      {/* Server-calculated KPI Strip */}
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))',
          gap: 12,
          marginBottom: 20,
        }}
      >
        {[
          { label: 'Submitted', value: stats?.totalSubmitted },
          { label: 'In progress', value: inProgressCount },
          { label: 'Shortlisted', value: stats?.shortlisted },
          { label: 'Upcoming interviews', value: stats?.upcomingInterviews },
          { label: 'Offers received', value: stats?.offersReceived },
          { label: 'Pending follow-ups', value: stats?.upcomingFollowUps },
        ].map((kpi) => (
          <div key={kpi.label} className="jp-card" style={{ padding: '14px 16px' }}>
            <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>{kpi.label}</p>
            <p className="jp-tabular" style={{ marginTop: 4, fontSize: '1.5rem', fontWeight: 600, color: 'var(--text-primary)' }}>
              {kpi.value != null ? kpi.value : '—'}
            </p>
          </div>
        ))}
      </div>

      {/* Search & Filter Bar */}
      <div className="jp-card" style={{ padding: 16, marginBottom: 20 }}>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <div className="jp-input-wrap" style={{ flex: '1 1 240px' }}>
            <span className="jp-input-icon"><SearchIcon size={15} /></span>
            <input
              className="jp-input jp-input--with-icon"
              placeholder="Search by company name"
              aria-label="Search applications by company"
              value={companyQuery}
              onChange={(e) => setCompanyQuery(e.target.value)}
            />
          </div>
          <select
            className="jp-select"
            style={{ width: 185 }}
            aria-label="Filter by status"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as ApplicationStatus | '');
              setPage(0);
            }}
          >
            <option value="">All statuses</option>
            {(Object.keys(STATUS_LABELS) as ApplicationStatus[]).map((st) => (
              <option key={st} value={st}>{STATUS_LABELS[st]}</option>
            ))}
          </select>
          <select
            className="jp-select"
            style={{ width: 185 }}
            aria-label="Sort applications"
            value={sort}
            onChange={(e) => {
              setSort(e.target.value);
              setPage(0);
            }}
          >
            <option value="updatedAt,desc">Recently updated</option>
            <option value="appliedAt,desc">Recently applied</option>
            <option value="snapshotCompanyName,asc">Company (A–Z)</option>
            <option value="snapshotMatchScore,desc">Highest match</option>
          </select>
          <Button variant="secondary" size="md" onClick={() => setShowFilters((v) => !v)}>
            Filters
          </Button>
        </div>

        {showFilters ? (
          <div className="jp-form-grid-2" style={{ marginTop: 14, paddingTop: 14, borderTop: '1px solid var(--border-subtle)', gap: 12 }}>
            <div className="jp-field">
              <label htmlFor="app-loc" className="jp-field__label">Location</label>
              <input
                id="app-loc"
                className="jp-input"
                placeholder="e.g. Bengaluru, Remote"
                value={locationFilter}
                onChange={(e) => {
                  setLocationFilter(e.target.value);
                  setPage(0);
                }}
              />
            </div>
            <div className="jp-row" style={{ gap: 18, alignItems: 'flex-end', paddingBottom: 6 }}>
              <label className="jp-check">
                <input
                  type="checkbox"
                  checked={hasFollowUpOnly}
                  onChange={(e) => {
                    setHasFollowUpOnly(e.target.checked);
                    setPage(0);
                  }}
                />
                <span>Pending follow-ups</span>
              </label>
              <label className="jp-check">
                <input
                  type="checkbox"
                  checked={hasInterviewsOnly}
                  onChange={(e) => {
                    setHasInterviewsOnly(e.target.checked);
                    setPage(0);
                  }}
                />
                <span>Upcoming interviews</span>
              </label>
            </div>
          </div>
        ) : null}
      </div>

      {/* Results Header */}
      <div className="jp-row-between" style={{ marginBottom: 12, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
        <span className="jp-tabular">
          {loading ? 'Loading applications…' : `${apps.length} of ${totalElements} application${totalElements === 1 ? '' : 's'} shown`}
        </span>
      </div>

      {/* Main Content */}
      {error ? (
        <ErrorState title="Could not load applications" description={error} onRetry={loadApps} />
      ) : loading ? (
        <div className="jp-stack" style={{ gap: 12 }}>
          {[0, 1, 2].map((i) => (
            <div key={i} className="jp-card jp-stack">
              <Skeleton width="50%" height={18} />
              <Skeleton width="35%" height={13} />
            </div>
          ))}
        </div>
      ) : apps.length === 0 ? (
        <EmptyState
          title="No applications tracked yet"
          description="Save an opportunity and click Track Application or Mark as Applied to start managing your pipeline."
          actionLabel="Discover jobs"
          onAction={onNavigateDiscover}
        />
      ) : (
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: selectedApp ? 'minmax(0, 1.25fr) minmax(0, 0.75fr)' : '1fr',
            gap: 20,
            alignItems: 'start',
          }}
        >
          {mode === 'board' ? (
            <div style={{ display: 'flex', gap: 14, overflowX: 'auto', paddingBottom: 8 }}>
              {BOARD_GROUPS.map((group) => {
                const items = groupedBoard[group.id] ?? [];
                return (
                  <section
                    key={group.id}
                    aria-label={`${group.label} column`}
                    style={{
                      minWidth: 256,
                      width: 268,
                      flexShrink: 0,
                      background: 'var(--bg-secondary)',
                      border: '1px solid var(--border-subtle)',
                      borderRadius: 'var(--radius-lg)',
                      padding: 12,
                    }}
                  >
                    <div className="jp-row-between" style={{ marginBottom: 10, padding: '0 4px' }}>
                      <h3 style={{ fontSize: '0.85rem', fontWeight: 600, color: 'var(--text-primary)' }}>
                        {group.label}
                      </h3>
                      <Badge tone="neutral">{items.length}</Badge>
                    </div>
                    <div className="jp-stack" style={{ gap: 10 }}>
                      {items.length === 0 ? (
                        <p style={{ fontSize: '0.78rem', color: 'var(--text-muted)', padding: '12px 6px' }}>
                          No applications
                        </p>
                      ) : (
                        items.map((app) => {
                          const followUp = formatFollowUpIndicator(app.followUpDate);
                          const isSelected = selectedApp?.id === app.id;
                          return (
                            <article
                              key={app.id}
                              role="button"
                              tabIndex={0}
                              className={`jp-card jp-card--interactive ${isSelected ? 'jp-card--elevated' : ''}`}
                              style={{
                                padding: 14,
                                cursor: 'pointer',
                                borderColor: isSelected ? 'var(--border-focus)' : undefined,
                              }}
                              onClick={() => openDetail(app)}
                              onKeyDown={(e) => {
                                if (e.key === 'Enter' || e.key === ' ') {
                                  e.preventDefault();
                                  void openDetail(app);
                                }
                              }}
                            >
                              <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 6 }}>
                                <p style={{ fontWeight: 600, fontSize: '0.9rem', color: 'var(--text-primary)' }}>
                                  {app.snapshotJobTitle || 'Role'}
                                </p>
                                {app.snapshotMatchScore != null ? (
                                  <span className="jp-tabular" style={{ fontSize: '0.78rem', color: 'var(--accent-positive)' }}>
                                    {Math.round(Number(app.snapshotMatchScore))}%
                                  </span>
                                ) : null}
                              </div>
                              <p style={{ marginTop: 2, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                                {app.snapshotCompanyName || 'Employer'}
                              </p>
                              <div className="jp-row" style={{ marginTop: 10, gap: 6, flexWrap: 'wrap' }}>
                                <Badge tone={STATUS_TONE[app.status]}>{STATUS_LABELS[app.status]}</Badge>
                                {followUp ? <Badge tone={followUp.tone}>Follow-up: {followUp.label}</Badge> : null}
                              </div>
                              <p style={{ marginTop: 8, fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                                {app.appliedAt ? `Applied ${formatDate(app.appliedAt)}` : `Updated ${formatDate(app.updatedAt)}`}
                              </p>
                            </article>
                          );
                        })
                      )}
                    </div>
                  </section>
                );
              })}
            </div>
          ) : (
            <div>
              <div className="jp-card" style={{ padding: 0, overflowX: 'auto' }}>
                <table className="jp-table" style={{ width: '100%', borderCollapse: 'collapse' }}>
                  <thead>
                    <tr style={{ borderBottom: '1px solid var(--border-subtle)', textAlign: 'left', fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                      <th style={{ padding: '12px 16px' }}>Company</th>
                      <th style={{ padding: '12px 16px' }}>Role</th>
                      <th style={{ padding: '12px 16px' }}>Status</th>
                      <th style={{ padding: '12px 16px' }}>Match</th>
                      <th style={{ padding: '12px 16px' }}>Applied</th>
                      <th style={{ padding: '12px 16px' }}>Follow-up</th>
                    </tr>
                  </thead>
                  <tbody>
                    {apps.map((app) => {
                      const followUp = formatFollowUpIndicator(app.followUpDate);
                      return (
                        <tr
                          key={app.id}
                          style={{ borderBottom: '1px solid var(--border-subtle)', cursor: 'pointer' }}
                          onClick={() => openDetail(app)}
                        >
                          <td style={{ padding: '14px 16px', fontWeight: 500, color: 'var(--text-primary)' }}>
                            {app.snapshotCompanyName || 'Employer'}
                          </td>
                          <td style={{ padding: '14px 16px', color: 'var(--text-secondary)' }}>
                            {app.snapshotJobTitle || 'Role'}
                          </td>
                          <td style={{ padding: '14px 16px' }}>
                            <Badge tone={STATUS_TONE[app.status]}>{STATUS_LABELS[app.status]}</Badge>
                          </td>
                          <td style={{ padding: '14px 16px' }} className="jp-tabular">
                            {app.snapshotMatchScore != null ? `${Number(app.snapshotMatchScore).toFixed(1)}%` : 'Not recorded'}
                          </td>
                          <td style={{ padding: '14px 16px', fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                            {formatDate(app.appliedAt)}
                          </td>
                          <td style={{ padding: '14px 16px' }}>
                            {followUp ? <Badge tone={followUp.tone}>{followUp.label}</Badge> : '—'}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
              <div style={{ marginTop: 12 }}>
                <Pagination page={page + 1} totalPages={totalPages} onChange={(p) => setPage(p - 1)} />
              </div>
            </div>
          )}

          {/* Application Detail Side Panel */}
          {selectedApp ? (
            <aside
              className="jp-card jp-card--elevated"
              style={{ position: 'sticky', top: 84, padding: 24, maxHeight: 'calc(100vh - 108px)', overflowY: 'auto' }}
              aria-label="Application details"
            >
              <div className="jp-row-between" style={{ alignItems: 'flex-start', marginBottom: 16 }}>
                <div>
                  <h3 style={{ fontSize: '1.15rem', fontWeight: 600 }}>{selectedApp.snapshotJobTitle || 'Role'}</h3>
                  <p style={{ marginTop: 3, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                    {selectedApp.snapshotCompanyName || 'Employer'}
                    {selectedApp.snapshotLocation ? ` · ${selectedApp.snapshotLocation}` : ''}
                  </p>
                </div>
                <Button variant="ghost" size="sm" aria-label="Close application details" onClick={() => setSelectedApp(null)}>
                  <CloseIcon size={16} />
                </Button>
              </div>

              <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap', marginBottom: 16 }}>
                <Badge tone={STATUS_TONE[selectedApp.status]}>{STATUS_LABELS[selectedApp.status]}</Badge>
                {isSafeExternalUrl(selectedApp.applicationUrl) ? (
                  <a
                    href={selectedApp.applicationUrl!}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="jp-btn jp-btn--ghost jp-btn--sm"
                  >
                    Official posting <ArrowUpRightIcon size={13} />
                  </a>
                ) : null}
              </div>

              {/* Status Transitions */}
              {ALLOWED_TRANSITIONS[selectedApp.status].length > 0 ? (
                <section style={{ marginBottom: 18 }}>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)', marginBottom: 8 }}>
                    Move status
                  </p>
                  <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                    {ALLOWED_TRANSITIONS[selectedApp.status].map((next) => (
                      <Button
                        key={next}
                        variant={next === 'SUBMITTED' ? 'primary' : 'secondary'}
                        size="sm"
                        disabled={transitionBusy}
                        onClick={() => requestStatusChange(selectedApp, next)}
                      >
                        {next === 'SUBMITTED' ? 'Mark as applied' : STATUS_LABELS[next]}
                      </Button>
                    ))}
                  </div>
                </section>
              ) : null}

              {/* Historical Resume & Match Snapshot */}
              <section style={{ padding: 14, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)', border: '1px solid var(--border-subtle)', marginBottom: 18 }}>
                <h4 style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 8 }}>Submission snapshot</h4>
                <div className="jp-stack" style={{ gap: 4, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  <p>
                    Resume used:{' '}
                    <strong style={{ color: 'var(--text-primary)' }}>
                      {selectedApp.snapshotResumeName || 'Not recorded'}
                    </strong>
                  </p>
                  <p>
                    Match score at submission:{' '}
                    <strong className="jp-tabular" style={{ color: 'var(--text-primary)' }}>
                      {selectedApp.snapshotMatchScore != null ? `${Number(selectedApp.snapshotMatchScore).toFixed(1)}%` : 'Not recorded'}
                    </strong>
                  </p>
                  <p>Reference #: <strong style={{ color: 'var(--text-primary)' }}>{selectedApp.referenceNumber || 'Not recorded'}</strong></p>
                  <p>Applied date: <strong style={{ color: 'var(--text-primary)' }}>{selectedApp.appliedAt ? formatDate(selectedApp.appliedAt) : 'Not submitted yet'}</strong></p>
                </div>
              </section>

              {/* Editable Follow-up & Notes */}
              <section style={{ marginBottom: 18 }}>
                <h4 style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 8 }}>Follow-up & notes</h4>
                <div className="jp-stack" style={{ gap: 10 }}>
                  <div className="jp-field">
                    <label htmlFor="det-fu" className="jp-field__label">Follow-up date</label>
                    <input
                      id="det-fu"
                      type="date"
                      className="jp-input"
                      value={followUpDraft}
                      onChange={(e) => setFollowUpDraft(e.target.value)}
                    />
                  </div>
                  <div className="jp-field">
                    <label htmlFor="det-notes" className="jp-field__label">Notes</label>
                    <textarea
                      id="det-notes"
                      className="jp-input"
                      rows={3}
                      value={notesDraft}
                      onChange={(e) => setNotesDraft(e.target.value)}
                    />
                  </div>
                  <Button variant="secondary" size="sm" loading={savingMeta} onClick={handleSaveMetadata}>
                    Save changes
                  </Button>
                </div>
              </section>

              {/* Existing Interviews / Recruiter / Offer (Read-only preview) */}
              {interviews.length > 0 ? (
                <section style={{ marginBottom: 18 }}>
                  <h4 style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 8 }}>Interviews & assessments</h4>
                  <div className="jp-stack" style={{ gap: 6 }}>
                    {interviews.map((iv) => (
                      <div key={iv.id} style={{ padding: '10px 12px', borderRadius: 'var(--radius-sm)', background: 'var(--bg-secondary)', fontSize: 'var(--text-label)' }}>
                        <p style={{ fontWeight: 600, color: 'var(--text-primary)' }}>{iv.title}</p>
                        <p style={{ color: 'var(--text-muted)' }}>
                          {iv.status} {iv.scheduledAt ? `· ${formatDateTime(iv.scheduledAt)}` : ''}
                        </p>
                      </div>
                    ))}
                  </div>
                </section>
              ) : null}

              {recruiter ? (
                <section style={{ marginBottom: 18 }}>
                  <h4 style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 6 }}>Recruiter contact</h4>
                  <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-primary)' }}>{recruiter.name}</p>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                    {recruiter.designation || recruiter.company || ''}
                    {recruiter.email ? ` · ${recruiter.email}` : ''}
                  </p>
                </section>
              ) : null}

              {offer ? (
                <section style={{ marginBottom: 18 }}>
                  <h4 style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 6 }}>Offer summary</h4>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                    {offer.offeredDesignation || 'Offer recorded'} · Decision: {offer.decision || 'PENDING'}
                  </p>
                </section>
              ) : null}

              {/* Chronological Activity Timeline */}
              <section style={{ paddingTop: 14, borderTop: '1px solid var(--border-subtle)' }}>
                <h4 style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 12 }}>Activity timeline</h4>
                {detailLoading ? (
                  <Skeleton width="80%" height={14} />
                ) : history.length === 0 ? (
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>No activity recorded yet.</p>
                ) : (
                  <ol style={{ listStyle: 'none', padding: 0, margin: 0, display: 'flex', flexDirection: 'column', gap: 14 }}>
                    {history.map((ev) => (
                      <li key={ev.id} style={{ position: 'relative', paddingLeft: 18, borderLeft: '1px solid var(--border-elevated)' }}>
                        <span
                          aria-hidden="true"
                          style={{
                            position: 'absolute',
                            left: -5,
                            top: 4,
                            width: 9,
                            height: 9,
                            borderRadius: 99,
                            background: 'var(--accent-primary)',
                          }}
                        />
                        <p style={{ fontSize: '0.84rem', fontWeight: 500, color: 'var(--text-primary)' }}>
                          {STATUS_LABELS[ev.toStatus]}
                        </p>
                        <p style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                          {formatDateTime(ev.occurredAt)}
                        </p>
                        {ev.comment ? (
                          <p style={{ marginTop: 3, fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                            {ev.comment}
                          </p>
                        ) : null}
                      </li>
                    ))}
                  </ol>
                )}
              </section>
            </aside>
          ) : null}
        </div>
      )}

      <MarkAsAppliedModal
        open={Boolean(applyTarget)}
        companyName={applyTarget?.snapshotCompanyName ?? 'Employer'}
        jobTitle={applyTarget?.snapshotJobTitle ?? 'Role'}
        defaultResumeId={applyTarget?.resumeId}
        submitting={applySubmitting}
        error={applyError}
        onCancel={() => setApplyTarget(null)}
        onConfirm={handleConfirmApplied}
      />

      <Modal
        open={Boolean(confirmTransition)}
        onClose={() => setConfirmTransition(null)}
        title={confirmTransition ? `Confirm ${STATUS_LABELS[confirmTransition.toStatus]}` : 'Confirm change'}
        description="Please confirm this significant application status update."
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setConfirmTransition(null)}>Cancel</Button>
            <Button
              variant="primary"
              loading={transitionBusy}
              onClick={() =>
                confirmTransition &&
                void executeStatusTransition(confirmTransition.app, confirmTransition.toStatus, transitionComment, confirmTransition.correction)
              }
            >
              Confirm
            </Button>
          </div>
        }
      >
        <div className="jp-field">
          <label htmlFor="tr-comment" className="jp-field__label">Comment (optional)</label>
          <textarea
            id="tr-comment"
            className="jp-input"
            rows={3}
            placeholder="Record reason or feedback..."
            value={transitionComment}
            onChange={(e) => setTransitionComment(e.target.value)}
          />
        </div>
      </Modal>
    </div>
  );
}
