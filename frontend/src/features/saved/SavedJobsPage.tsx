import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type { JobMatchItem, PublicJobDetailItem, SavedJobItem } from '../../api/models';
import { applicationsApi, jobsApi, matchesApi, savedJobsApi } from '../../api/services';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, CloseIcon, SearchIcon } from '../../components/ui/Icons';
import { MatchRing } from '../../components/ui/MatchRing';
import { Badge, EmptyState, ErrorState, Pagination, SegmentedControl, Skeleton } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';
import { useSavedJobs } from '../../state/SavedJobsContext';
import { MarkAsAppliedModal, type MarkAsAppliedFormValues } from '../applications/MarkAsAppliedModal';

type ViewMode = 'cards' | 'list';
type StatusFilter = 'all' | 'active' | 'expired' | 'applied' | 'not_applied';
type SortMode = 'saved_desc' | 'company_asc' | 'title_asc';

const PAGE_SIZE = 12;

function getCompanyInitials(name?: string): string {
  if (!name) return 'JP';
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0]!.slice(0, 2).toUpperCase();
  return `${parts[0]![0] ?? ''}${parts[1]![0] ?? ''}`.toUpperCase();
}

function formatDate(iso?: string | null): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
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

export function SavedJobsPage({
  onNavigateDiscover,
  onNavigateApplications,
  onNotify,
}: {
  onNavigateDiscover: () => void;
  onNavigateApplications: () => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const { busyIds, markKnownSaved, removeSaved } = useSavedJobs();
  const [viewMode, setViewMode] = useState<ViewMode>('cards');
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');
  const [sortMode, setSortMode] = useState<SortMode>('saved_desc');
  const [page, setPage] = useState(0);

  const [items, setItems] = useState<SavedJobItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [matchMap, setMatchMap] = useState<Record<string, JobMatchItem>>({});
  const [selectedJob, setSelectedJob] = useState<SavedJobItem | null>(null);
  const [selectedDetail, setSelectedDetail] = useState<PublicJobDetailItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [trackingId, setTrackingId] = useState<string | null>(null);
  const [applyTarget, setApplyTarget] = useState<SavedJobItem | null>(null);
  const [applySubmitting, setApplySubmitting] = useState(false);
  const [applyError, setApplyError] = useState<string | null>(null);

  const reqSeq = useRef(0);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(t);
  }, [query]);

  useEffect(() => {
    matchesApi
      .listLatest(100, false)
      .then((res) => {
        const next: Record<string, JobMatchItem> = {};
        for (const m of res.content ?? []) {
          if (m.latest) next[m.jobId] = m;
        }
        setMatchMap(next);
      })
      .catch(() => {});
  }, []);

  const loadPage = useCallback(async (targetPage = page) => {
    const seq = ++reqSeq.current;
    setLoading(true);
    setError(null);
    try {
      const statusParam = statusFilter === 'active' ? 'ACTIVE' : statusFilter === 'expired' ? 'EXPIRED' : '';
      const appliedParam = statusFilter === 'applied' ? true : statusFilter === 'not_applied' ? false : undefined;
      const res = await savedJobsApi.search({
        q: debouncedQuery,
        status: statusParam,
        applied: appliedParam,
        sortBy: sortMode,
        page: targetPage,
        size: PAGE_SIZE,
      });
      if (seq !== reqSeq.current) return;
      const pageItems = res.content ?? [];
      const total = res.totalElements ?? 0;
      const pages = Math.max(1, res.totalPages ?? 1);
      // Handle removing the final item on a page cleanly by stepping back.
      if (pageItems.length === 0 && targetPage > 0 && targetPage >= pages) {
        setPage(pages - 1);
        return;
      }
      setItems(pageItems);
      setTotalElements(total);
      setTotalPages(pages);
      markKnownSaved(pageItems.map((i) => i.jobId));
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load saved jobs.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [page, debouncedQuery, statusFilter, sortMode, markKnownSaved]);

  useEffect(() => {
    void loadPage(page);
  }, [loadPage, page]);

  useEffect(() => {
    if (!selectedJob) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setSelectedJob(null);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [selectedJob]);

  const handleOpenDetail = async (item: SavedJobItem) => {
    setSelectedJob(item);
    setSelectedDetail(null);
    setDetailLoading(true);
    try {
      const detail = await jobsApi.getById(item.jobId);
      setSelectedDetail(detail);
    } catch {
      // Expired/closed jobs fall back gracefully.
    } finally {
      setDetailLoading(false);
    }
  };

  const handleRemove = useCallback(
    async (jobId: string) => {
      const res = await removeSaved(jobId);
      if (res.ok) {
        onNotify('Removed from saved jobs.');
        if (selectedJob?.jobId === jobId) setSelectedJob(null);
        await loadPage(page);
      } else if (res.error) {
        onNotify(res.error, 'negative');
      }
    },
    [removeSaved, onNotify, selectedJob, loadPage, page]
  );

  const handleTrackApplication = async (item: SavedJobItem) => {
    if (trackingId) return;
    setTrackingId(item.jobId);
    try {
      const match = matchMap[item.jobId];
      await applicationsApi.create({
        jobId: item.jobId,
        jobMatchId: match?.id ?? null,
        resumeId: match?.resumeId ?? null,
        applicationUrl: item.applicationUrl || null,
        applicationSource: 'JOBPILOT_SAVED',
      });
      onNotify('Added to Application Tracker.', 'positive');
      onNavigateApplications();
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        onNotify('Already tracked in Applications.', 'default');
        onNavigateApplications();
      } else {
        onNotify(err instanceof ApiError ? err.message : 'Unable to track application.', 'negative');
      }
    } finally {
      setTrackingId(null);
    }
  };

  const handleConfirmApplied = async (values: MarkAsAppliedFormValues) => {
    if (!applyTarget || applySubmitting) return;
    setApplySubmitting(true);
    setApplyError(null);
    try {
      let appId: string | null = null;
      try {
        const match = matchMap[applyTarget.jobId];
        const created = await applicationsApi.create({
          jobId: applyTarget.jobId,
          jobMatchId: match?.id ?? null,
          resumeId: values.resumeId ?? match?.resumeId ?? null,
          applicationUrl: applyTarget.applicationUrl || null,
          applicationSource: 'COMPANY_PORTAL',
          referenceNumber: values.referenceNumber,
        });
        appId = created.id;
      } catch (err) {
        if (err instanceof ApiError && err.status === 409) {
          const existing = await applicationsApi.list({ company: applyTarget.companyName, jobTitle: applyTarget.jobTitle, size: 5 });
          const matched = (existing.content ?? []).find((a) => a.jobId === applyTarget.jobId);
          appId = matched?.id ?? null;
        } else {
          throw err;
        }
      }
      if (!appId) {
        throw new Error('Could not locate existing application record.');
      }
      await applicationsApi.markApplied(appId, values);
      onNotify('Application marked as submitted.', 'positive');
      setApplyTarget(null);
      await loadPage(page);
    } catch (err) {
      setApplyError(err instanceof ApiError ? err.message : 'Could not record application submission.');
    } finally {
      setApplySubmitting(false);
    }
  };

  const hasFilters = Boolean(query || statusFilter !== 'all');

  return (
    <div className="jp-reveal">
      <div className="jp-hero-row" style={{ marginBottom: 20, gap: 16 }}>
        <div>
          <h2 className="jp-page-title">Saved Jobs</h2>
          <p className="jp-page-subtitle jp-tabular">
            {totalElements} bookmarked opportunit{totalElements === 1 ? 'y' : 'ies'}. Saving a job never submits an application.
          </p>
        </div>
        <div className="jp-row" style={{ gap: 10 }}>
          <SegmentedControl
            label="Saved jobs view mode"
            value={viewMode}
            onChange={setViewMode}
            options={[
              { value: 'cards', label: 'Cards' },
              { value: 'list', label: 'List' },
            ]}
          />
          <Button variant="secondary" size="sm" onClick={() => void loadPage(page)} disabled={loading}>
            Refresh
          </Button>
        </div>
      </div>

      {/* Search, Filter & Sort */}
      <div className="jp-card" style={{ padding: 16, marginBottom: 20 }}>
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
          <div className="jp-input-wrap" style={{ flex: '1 1 240px' }}>
            <span className="jp-input-icon"><SearchIcon size={15} /></span>
            <input
              className="jp-input jp-input--with-icon"
              placeholder="Search saved jobs by title or company"
              aria-label="Search saved jobs"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
          <select
            className="jp-select"
            style={{ width: 170 }}
            aria-label="Filter saved jobs"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as StatusFilter);
              setPage(0);
            }}
          >
            <option value="all">All statuses</option>
            <option value="active">Active only</option>
            <option value="expired">Expired / closed</option>
            <option value="applied">Already applied</option>
            <option value="not_applied">Not applied yet</option>
          </select>
          <select
            className="jp-select"
            style={{ width: 175 }}
            aria-label="Sort saved jobs"
            value={sortMode}
            onChange={(e) => {
              setSortMode(e.target.value as SortMode);
              setPage(0);
            }}
          >
            <option value="saved_desc">Recently saved</option>
            <option value="company_asc">Company (A–Z)</option>
            <option value="title_asc">Job title (A–Z)</option>
          </select>
          {hasFilters ? (
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setQuery('');
                setDebouncedQuery('');
                setStatusFilter('all');
                setPage(0);
              }}
            >
              Clear
            </Button>
          ) : null}
        </div>
      </div>

      {/* Main Content */}
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: selectedJob ? 'minmax(0, 1.15fr) minmax(0, 0.85fr)' : '1fr',
          gap: 20,
          alignItems: 'start',
        }}
      >
        <div>
          {error ? (
            <ErrorState title="Could not load saved jobs" description={error} onRetry={() => void loadPage(page)} />
          ) : loading ? (
            <div className="jp-stack" style={{ gap: 12 }}>
              {[0, 1, 2].map((i) => (
                <div key={i} className="jp-card jp-stack">
                  <Skeleton width="55%" height={18} />
                  <Skeleton width="35%" height={13} />
                </div>
              ))}
            </div>
          ) : items.length === 0 ? (
            hasFilters ? (
              <EmptyState
                title="No saved jobs match your filters"
                description="Try clearing your search or status filter."
                actionLabel="Clear filters"
                onAction={() => {
                  setQuery('');
                  setDebouncedQuery('');
                  setStatusFilter('all');
                  setPage(0);
                }}
              />
            ) : (
              <EmptyState
                title="No saved jobs yet"
                description="Bookmark interesting roles from Discover Jobs or Recommended Jobs to review and track them here."
                actionLabel="Discover jobs"
                onAction={onNavigateDiscover}
              />
            )
          ) : viewMode === 'cards' ? (
            <div className="jp-stack" style={{ gap: 14 }}>
              {items.map((item) => {
                const match = matchMap[item.jobId];
                const isActive = item.jobStatus === 'ACTIVE';
                const safeUrl = isSafeExternalUrl(item.applicationUrl) ? item.applicationUrl : null;
                const isBusy = busyIds.has(item.jobId);

                return (
                  <TiltCard
                    key={item.id}
                    className={`jp-card jp-card--interactive ${selectedJob?.id === item.id ? 'jp-card--elevated' : ''}`}
                  >
                    <article style={{ padding: '20px 22px' }}>
                      <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 14 }}>
                        <div className="jp-row" style={{ gap: 14, alignItems: 'flex-start', minWidth: 0 }}>
                          <div
                            aria-hidden="true"
                            style={{
                              width: 42,
                              height: 42,
                              borderRadius: 12,
                              background: 'var(--surface-elevated)',
                              border: '1px solid var(--border-elevated)',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              fontWeight: 600,
                              fontSize: '0.85rem',
                              flexShrink: 0,
                            }}
                          >
                            {getCompanyInitials(item.companyName)}
                          </div>
                          <div style={{ minWidth: 0 }}>
                            <h3 style={{ fontSize: 'var(--text-card)', fontWeight: 600, color: 'var(--text-primary)' }}>
                              {item.jobTitle}
                            </h3>
                            <p style={{ marginTop: 2, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                              {item.companyName}
                            </p>
                          </div>
                        </div>

                        {match ? <MatchRing score={Number(match.matchScore)} size={54} /> : null}
                      </div>

                      <div className="jp-row" style={{ marginTop: 12, gap: 6, flexWrap: 'wrap' }}>
                        <Badge tone={isActive ? 'positive' : 'warning'}>
                          {isActive ? 'Active' : item.jobStatus}
                        </Badge>
                        {item.alreadyApplied ? <Badge tone="accent">Applied</Badge> : null}
                        {match?.confidenceLevel ? (
                          <Badge tone="neutral">{match.confidenceLevel} confidence</Badge>
                        ) : null}
                        {match?.stale ? <Badge tone="warning">Match stale</Badge> : null}
                        <span style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                          Saved {formatDate(item.savedAt)}
                        </span>
                      </div>

                      <div className="jp-row" style={{ marginTop: 16, gap: 8, flexWrap: 'wrap' }}>
                        <Button variant="ghost" size="sm" onClick={() => handleOpenDetail(item)}>
                          View details
                        </Button>
                        {!item.alreadyApplied && isActive ? (
                          <>
                            <Button
                              variant="secondary"
                              size="sm"
                              loading={trackingId === item.jobId}
                              onClick={() => handleTrackApplication(item)}
                            >
                              Track application
                            </Button>
                            <Button
                              variant="primary"
                              size="sm"
                              onClick={() => {
                                setApplyError(null);
                                setApplyTarget(item);
                              }}
                            >
                              Mark as applied
                            </Button>
                          </>
                        ) : null}
                        {safeUrl ? (
                          <a
                            href={safeUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="jp-btn jp-btn--ghost jp-btn--sm"
                          >
                            Official posting <ArrowUpRightIcon size={13} />
                          </a>
                        ) : null}
                        <Button
                          variant="ghost"
                          size="sm"
                          loading={isBusy}
                          onClick={() => handleRemove(item.jobId)}
                        >
                          Remove
                        </Button>
                      </div>
                    </article>
                  </TiltCard>
                );
              })}
            </div>
          ) : (
            <div className="jp-card" style={{ padding: 0, overflowX: 'auto' }}>
              <table className="jp-table" style={{ width: '100%', borderCollapse: 'collapse' }}>
                <thead>
                  <tr style={{ borderBottom: '1px solid var(--border-subtle)', textAlign: 'left', fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                    <th style={{ padding: '12px 16px' }}>Role</th>
                    <th style={{ padding: '12px 16px' }}>Company</th>
                    <th style={{ padding: '12px 16px' }}>Status</th>
                    <th style={{ padding: '12px 16px' }}>Match</th>
                    <th style={{ padding: '12px 16px' }}>Saved</th>
                    <th style={{ padding: '12px 16px', textAlign: 'right' }}>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((item) => {
                    const match = matchMap[item.jobId];
                    const isActive = item.jobStatus === 'ACTIVE';
                    return (
                      <tr key={item.id} style={{ borderBottom: '1px solid var(--border-subtle)' }}>
                        <td style={{ padding: '14px 16px', fontWeight: 500, color: 'var(--text-primary)' }}>{item.jobTitle}</td>
                        <td style={{ padding: '14px 16px', color: 'var(--text-secondary)' }}>{item.companyName}</td>
                        <td style={{ padding: '14px 16px' }}>
                          <div className="jp-row" style={{ gap: 6 }}>
                            <Badge tone={isActive ? 'positive' : 'warning'}>{isActive ? 'Active' : item.jobStatus}</Badge>
                            {item.alreadyApplied ? <Badge tone="accent">Applied</Badge> : null}
                          </div>
                        </td>
                        <td style={{ padding: '14px 16px' }} className="jp-tabular">
                          {match ? `${Number(match.matchScore).toFixed(1)}%` : '—'}
                        </td>
                        <td style={{ padding: '14px 16px', color: 'var(--text-muted)', fontSize: 'var(--text-label)' }}>
                          {formatDate(item.savedAt)}
                        </td>
                        <td style={{ padding: '14px 16px', textAlign: 'right' }}>
                          <div className="jp-row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                            <Button variant="ghost" size="sm" onClick={() => handleOpenDetail(item)}>Details</Button>
                            {!item.alreadyApplied && isActive ? (
                              <Button variant="secondary" size="sm" onClick={() => { setApplyError(null); setApplyTarget(item); }}>
                                Applied
                              </Button>
                            ) : null}
                            <Button variant="ghost" size="sm" loading={busyIds.has(item.jobId)} onClick={() => handleRemove(item.jobId)}>
                              Remove
                            </Button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}

          {!loading && items.length > 0 ? (
            <div style={{ marginTop: 14 }}>
              <Pagination
                page={page + 1}
                totalPages={totalPages}
                onChange={(p) => setPage(p - 1)}
              />
            </div>
          ) : null}
        </div>

        {/* Detail Side Panel */}
        {selectedJob ? (
          <aside className="jp-card jp-card--elevated" style={{ position: 'sticky', top: 84, padding: 24 }}>
            <div className="jp-row-between" style={{ alignItems: 'flex-start', marginBottom: 14 }}>
              <div>
                <h3 style={{ fontSize: '1.15rem', fontWeight: 600 }}>{selectedJob.jobTitle}</h3>
                <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                  {selectedJob.companyName}
                </p>
              </div>
              <Button variant="ghost" size="sm" aria-label="Close details" onClick={() => setSelectedJob(null)}>
                <CloseIcon size={16} />
              </Button>
            </div>

            {selectedJob.jobStatus !== 'ACTIVE' ? (
              <div style={{ marginBottom: 14, padding: '10px 12px', borderRadius: 'var(--radius-md)', background: 'rgba(255,159,10,0.08)', border: '1px solid rgba(255,159,10,0.3)', fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                This posting is marked <strong>{selectedJob.jobStatus}</strong>. Your bookmark is preserved for reference.
              </div>
            ) : null}

            <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap', marginBottom: 16 }}>
              {isSafeExternalUrl(selectedJob.applicationUrl) ? (
                <a
                  href={selectedJob.applicationUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="jp-btn jp-btn--primary jp-btn--sm"
                >
                  Official posting <ArrowUpRightIcon size={13} />
                </a>
              ) : null}
              {!selectedJob.alreadyApplied && selectedJob.jobStatus === 'ACTIVE' ? (
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => {
                    setApplyError(null);
                    setApplyTarget(selectedJob);
                  }}
                >
                  Mark as applied
                </Button>
              ) : null}
            </div>

            {detailLoading ? (
              <div className="jp-stack" style={{ gap: 8 }}>
                <Skeleton width="90%" height={13} />
                <Skeleton width="100%" height={13} />
                <Skeleton width="68%" height={13} />
              </div>
            ) : (
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', whiteSpace: 'pre-line', maxHeight: 360, overflowY: 'auto', lineHeight: 1.6 }}>
                {selectedDetail?.description || 'Open the official posting link above to view the full job description.'}
              </p>
            )}
          </aside>
        ) : null}
      </div>

      <MarkAsAppliedModal
        open={Boolean(applyTarget)}
        companyName={applyTarget?.companyName ?? ''}
        jobTitle={applyTarget?.jobTitle ?? ''}
        defaultResumeId={applyTarget ? matchMap[applyTarget.jobId]?.resumeId : null}
        submitting={applySubmitting}
        error={applyError}
        onCancel={() => setApplyTarget(null)}
        onConfirm={handleConfirmApplied}
      />
    </div>
  );
}
