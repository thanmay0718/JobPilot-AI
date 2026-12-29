import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type {
  NotificationItem,
  NotificationPreferenceDto,
  NotificationSummaryResponse,
} from '../../api/models';
import { notificationsApi } from '../../api/services';
import { useNotifications } from '../../state/NotificationContext';
import { useSavedJobs } from '../../state/SavedJobsContext';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, CloseIcon, SearchIcon } from '../../components/ui/Icons';
import { MatchRing } from '../../components/ui/MatchRing';
import { MatchScoreSlider } from '../../components/ui/MatchScoreSlider';
import { Badge, EmptyState, ErrorState, Pagination, SegmentedControl, Skeleton } from '../../components/ui/Primitives';
import {
  classifyNotificationPriority,
  clusterNotificationsInBucket,
  describeQuietHours,
  formatRelativeNotificationTime,
  groupNotificationsByTime,
  isSafeHttpUrl,
} from './notificationUtils';
import {
  ALL_DAYS,
  applyDayPreset,
  formatScheduleSummary,
  validateScheduleSlots,
  type DayCode,
  type EmailDeliveryMode,
} from './scheduleUtils';

type CategoryTab = 'ALL' | 'BEST_MATCHES' | 'CAREER_UPDATES' | 'ACCOUNT_SECURITY';
type ReadFilter = 'all' | 'unread' | 'read';

const DEFAULT_PREFS: NotificationPreferenceDto = {
  timezone: 'Asia/Kolkata',
  emailEnabled: true,
  whatsappEnabled: false,
  inAppEnabled: true,
  immediateEnabled: true,
  minMatchScore: 75,
  quietHoursStart: null,
  quietHoursEnd: null,
  deliveryMode: 'HYBRID',
  selectedDays: ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'],
  deliveryTimes: ['09:00'],
  digestSize: 5,
  instantMinMatchScore: 90,
  maxImmediatePerDay: 2,
  maxDigestsPerDay: 2,
  paused: false,
};

export function NotificationsPage({
  initialTab = 'feed',
  onNavigateRecommended,
  onNavigateApplications,
  onAnalyzeJob,
  onNotify,
}: {
  initialTab?: 'feed' | 'preferences';
  onNavigateRecommended: () => void;
  onNavigateApplications: () => void;
  onAnalyzeJob: (jobId: string) => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const { unreadCount, version, markAsRead, markAllAsRead, refreshUnreadCount } = useNotifications();
  const { savedIds, busyIds, toggleSave, syncStatusForJobIds } = useSavedJobs();

  const [view, setView] = useState<'feed' | 'preferences'>(initialTab);
  const [category, setCategory] = useState<CategoryTab>('ALL');
  const [readFilter, setReadFilter] = useState<ReadFilter>('all');
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [page, setPage] = useState(0);

  const [summary, setSummary] = useState<NotificationSummaryResponse | null>(null);
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [collapsedBuckets, setCollapsedBuckets] = useState<Set<string>>(new Set());
  const [expandedClusters, setExpandedClusters] = useState<Set<string>>(new Set());
  const [reconciling, setReconciling] = useState(false);
  const [selected, setSelected] = useState<NotificationItem | null>(null);

  // Preferences state
  const [prefs, setPrefs] = useState<NotificationPreferenceDto | null>(null);
  const [savedPrefsSnapshot, setSavedPrefsSnapshot] = useState<NotificationPreferenceDto | null>(null);
  const [prefsLoading, setPrefsLoading] = useState(false);
  const [prefsSaving, setPrefsSaving] = useState(false);
  const [prefsError, setPrefsError] = useState<string | null>(null);
  const [deliveryMode, setDeliveryMode] = useState<EmailDeliveryMode>('HYBRID');
  const [selectedDays, setSelectedDays] = useState<DayCode[]>([...ALL_DAYS]);
  const [deliveryTimes, setDeliveryTimes] = useState<string[]>(['09:00']);
  const [digestSize, setDigestSize] = useState<3 | 5 | 10>(5);

  const reqSeq = useRef(0);

  useEffect(() => {
    setView(initialTab);
  }, [initialTab]);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(t);
  }, [query]);

  const loadSummary = useCallback(async () => {
    try {
      const s = await notificationsApi.summary();
      setSummary(s);
    } catch {
      // Summary is supplementary; list error banner handles hard failures.
    }
  }, []);

  const loadFeed = useCallback(async () => {
    const seq = ++reqSeq.current;
    setLoading(true);
    setError(null);
    try {
      const unreadOnly = readFilter === 'unread' ? true : readFilter === 'read' ? false : undefined;
      const res = await notificationsApi.search({
        unreadOnly,
        category,
        q: debouncedQuery,
        page,
        size: 20,
      });
      if (seq !== reqSeq.current) return;
      const content = res.content ?? [];
      setItems(content);
      setTotalElements(res.totalElements ?? 0);
      setTotalPages(Math.max(1, res.totalPages ?? 1));
      const jobIds = content.map((n) => n.jobId).filter((id): id is string => Boolean(id));
      if (jobIds.length > 0) void syncStatusForJobIds(jobIds);
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load notifications right now.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [category, readFilter, debouncedQuery, page, syncStatusForJobIds]);

  const loadPreferences = useCallback(async () => {
    setPrefsLoading(true);
    setPrefsError(null);
    try {
      const data = await notificationsApi.getPreferences();
      setPrefs(data);
      setSavedPrefsSnapshot(data);
      if (data.deliveryMode) setDeliveryMode(data.deliveryMode as EmailDeliveryMode);
      if (data.selectedDays?.length) setSelectedDays(data.selectedDays as DayCode[]);
      if (data.deliveryTimes?.length) setDeliveryTimes(data.deliveryTimes);
      if (data.digestSize === 3 || data.digestSize === 5 || data.digestSize === 10) {
        setDigestSize(data.digestSize);
      }
    } catch (err) {
      setPrefsError(err instanceof ApiError ? err.message : 'Unable to load notification preferences.');
    } finally {
      setPrefsLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadSummary();
    void loadFeed();
  }, [loadSummary, loadFeed, version]);

  useEffect(() => {
    if (view === 'preferences' && !prefs) {
      void loadPreferences();
    }
  }, [view, prefs, loadPreferences]);

  useEffect(() => {
    if (!selected) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setSelected(null);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [selected]);

  const handleOpenItem = async (item: NotificationItem) => {
    setSelected(item);
    if (!item.read) {
      setItems((prev) => prev.map((n) => (n.id === item.id ? { ...n, read: true } : n)));
      await markAsRead(item.id);
      void loadSummary();
    }
  };

  const handleMarkAll = async () => {
    const res = await markAllAsRead();
    if (res.ok) {
      setItems((prev) => prev.map((n) => ({ ...n, read: true })));
      void loadSummary();
      onNotify('All notifications marked as read.', 'positive');
    } else {
      onNotify('Could not mark notifications as read.', 'negative');
    }
  };

  const handleSavePrefs = async () => {
    if (!prefs) return;
    const hasStart = Boolean(prefs.quietHoursStart?.trim());
    const hasEnd = Boolean(prefs.quietHoursEnd?.trim());
    if (hasStart !== hasEnd) {
      setPrefsError('Provide both quiet-hours start and end, or leave both empty.');
      return;
    }
    setPrefsSaving(true);
    setPrefsError(null);
    try {
      const updated = await notificationsApi.updatePreferences({
        ...prefs,
        quietHoursStart: hasStart ? prefs.quietHoursStart : null,
        quietHoursEnd: hasEnd ? prefs.quietHoursEnd : null,
        deliveryMode,
        selectedDays,
        deliveryTimes,
        digestSize,
        instantMinMatchScore: prefs.instantMinMatchScore ?? 90,
        maxImmediatePerDay: prefs.maxImmediatePerDay ?? 2,
        maxDigestsPerDay: deliveryTimes.length >= 2 ? 2 : (prefs.maxDigestsPerDay ?? 2),
        paused: Boolean(prefs.paused),
      });
      setPrefs(updated);
      setSavedPrefsSnapshot(updated);
      if (updated.deliveryMode) setDeliveryMode(updated.deliveryMode as EmailDeliveryMode);
      if (updated.selectedDays?.length) setSelectedDays(updated.selectedDays as DayCode[]);
      if (updated.deliveryTimes?.length) setDeliveryTimes(updated.deliveryTimes);
      if (updated.digestSize === 3 || updated.digestSize === 5 || updated.digestSize === 10) {
        setDigestSize(updated.digestSize);
      }
      void refreshUnreadCount();
      void loadSummary();
      onNotify('Notification preferences saved.', 'positive');
    } catch (err) {
      setPrefsError(err instanceof ApiError ? err.message : 'Unable to save preferences.');
    } finally {
      setPrefsSaving(false);
    }
  };

  const toggleBucket = (bucket: string) => {
    setCollapsedBuckets((prev) => {
      const next = new Set(prev);
      if (next.has(bucket)) next.delete(bucket);
      else next.add(bucket);
      return next;
    });
  };

  const toggleCluster = (clusterKey: string) => {
    setExpandedClusters((prev) => {
      const next = new Set(prev);
      if (next.has(clusterKey)) next.delete(clusterKey);
      else next.add(clusterKey);
      return next;
    });
  };

  const handleSyncNotifications = async () => {
    if (reconciling) return;
    setReconciling(true);
    try {
      const result = await notificationsApi.reconcile();
      if (result.created > 0) {
        onNotify(`Synced ${result.created} qualified recommendation${result.created === 1 ? '' : 's'} into your notification center.`, 'positive');
      } else if (result.alreadyNotified > 0 || result.inspected === 0) {
        onNotify('Your notification center is already up to date.', 'default');
      } else {
        onNotify('No eligible recommendations needed recovery.', 'default');
      }
      await Promise.all([loadSummary(), loadFeed(), refreshUnreadCount()]);
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to sync notifications right now.', 'warning');
    } finally {
      setReconciling(false);
    }
  };

  const isDirty = Boolean(
    prefs &&
      savedPrefsSnapshot &&
      (JSON.stringify(prefs) !== JSON.stringify(savedPrefsSnapshot) ||
        deliveryMode !== (savedPrefsSnapshot.deliveryMode ?? 'HYBRID') ||
        JSON.stringify(selectedDays) !== JSON.stringify(savedPrefsSnapshot.selectedDays ?? ALL_DAYS) ||
        JSON.stringify(deliveryTimes) !== JSON.stringify(savedPrefsSnapshot.deliveryTimes ?? ['09:00']) ||
        digestSize !== (savedPrefsSnapshot.digestSize ?? 5))
  );
  const scheduleValidation = prefs
    ? validateScheduleSlots(deliveryMode, selectedDays, deliveryTimes, prefs.quietHoursStart, prefs.quietHoursEnd)
    : { valid: true, errors: [], quietHoursConflict: false };
  const groups = groupNotificationsByTime(items);
  const spotlight = summary?.topSpotlight ?? null;
  const briefingHasData = Boolean(
    summary && (summary.exceptionalCount > 0 || summary.strongCount > 0 || summary.goodCount > 0 || summary.careerUpdatesCount > 0)
  );

  return (
    <div className="jp-reveal">
      {/* Header */}
      <div className="jp-hero-row" style={{ marginBottom: 20, gap: 16 }}>
        <div>
          <div className="jp-row" style={{ gap: 10, alignItems: 'center' }}>
            <h2 className="jp-page-title">Notifications</h2>
            {unreadCount > 0 ? <Badge tone="accent">{unreadCount} unread</Badge> : null}
          </div>
          <p className="jp-page-subtitle">
            Prioritized alerts curated strictly from your qualified personalized recommendations.
          </p>
        </div>

        <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap' }}>
          <SegmentedControl
            label="Notifications view"
            value={view}
            onChange={(next) => setView(next)}
            options={[
              { value: 'feed', label: 'Updates' },
              { value: 'preferences', label: 'Preferences' },
            ]}
          />
          {view === 'feed' ? (
            <>
              <Button variant="secondary" size="sm" onClick={() => { void loadSummary(); void loadFeed(); }} disabled={loading}>
                Refresh
              </Button>
              {unreadCount > 0 ? (
                <Button variant="ghost" size="sm" onClick={handleMarkAll}>
                  Mark all read
                </Button>
              ) : null}
            </>
          ) : null}
        </div>
      </div>

      {view === 'preferences' ? (
        <div className="jp-card" style={{ padding: 24, maxWidth: 760 }}>
          {prefsLoading ? (
            <div className="jp-stack" style={{ gap: 12 }}>
              <Skeleton width="45%" height={20} />
              <Skeleton width="100%" height={40} />
              <Skeleton width="80%" height={40} />
            </div>
          ) : prefsError && !prefs ? (
            <ErrorState title="Preferences unavailable" description={prefsError} onRetry={loadPreferences} />
          ) : prefs ? (
            <div className="jp-stack" style={{ gap: 22 }}>
              {summary ? (
                <div
                  style={{
                    padding: '14px 16px',
                    borderRadius: 'var(--radius-md)',
                    background: 'var(--surface-elevated)',
                    border: '1px solid var(--border-subtle)',
                    fontSize: 'var(--text-support)',
                    color: 'var(--text-secondary)',
                    display: 'grid',
                    gap: 6,
                  }}
                >
                  <strong style={{ color: 'var(--text-primary)' }}>Automation &amp; server delivery status</strong>
                  <span>
                    Auto-matching: <strong>{summary.autoMatchingEnabled ? 'Enabled' : 'Disabled on server'}</strong>
                    {' · '}
                    Notification sync: <strong>{summary.orchestrationEnabled ? 'Enabled' : 'Disabled on server'}</strong>
                  </span>
                  <span>
                    Gmail job alerts:{' '}
                    <strong>
                      {summary.serverGmailJobAlertsEnabled
                        ? summary.serverGmailDryRun
                          ? 'Dry-run mode (no real emails sent)'
                          : 'Enabled'
                        : 'Disabled on this server'}
                    </strong>
                    {summary.digestHourLocal != null ? ` · Daily digest hour: ${String(summary.digestHourLocal).padStart(2, '0')}:00 local` : ''}
                  </span>
                  {summary.qualifiedMatchesWithoutNotification != null && summary.qualifiedMatchesWithoutNotification > 0 ? (
                    <span>
                      <strong>{summary.qualifiedMatchesWithoutNotification}</strong> qualified recommendation
                      {summary.qualifiedMatchesWithoutNotification === 1 ? '' : 's'} not yet synced to Notifications.
                    </span>
                  ) : null}
                </div>
              ) : null}

              {prefsError ? (
                <p style={{ color: 'var(--accent-negative)', fontSize: 'var(--text-support)' }}>{prefsError}</p>
              ) : null}

              <section className="jp-stack" style={{ gap: 10 }}>
                <h3 style={{ fontSize: '0.95rem', fontWeight: 600 }}>Delivery Channels</h3>
                <label className="jp-check">
                  <input
                    type="checkbox"
                    checked={prefs.inAppEnabled}
                    onChange={(e) => setPrefs({ ...prefs, inAppEnabled: e.target.checked })}
                  />
                  <span>In-app notifications (Notification Center &amp; Bell)</span>
                </label>
                <label className="jp-check">
                  <input
                    type="checkbox"
                    checked={prefs.emailEnabled}
                    onChange={(e) => setPrefs({ ...prefs, emailEnabled: e.target.checked })}
                  />
                  <span>Gmail job recommendation alerts</span>
                </label>
                <label className="jp-check">
                  <input
                    type="checkbox"
                    checked={prefs.immediateEnabled}
                    onChange={(e) => setPrefs({ ...prefs, immediateEnabled: e.target.checked })}
                  />
                  <span>Allow immediate alerts for exceptional matches (otherwise digest-friendly)</span>
                </label>
              </section>

              <section className="jp-stack" style={{ gap: 10, paddingTop: 14, borderTop: '1px solid var(--border-subtle)' }}>
                <div className="jp-row-between" style={{ gap: 12, flexWrap: 'wrap' }}>
                  <div className="jp-row" style={{ gap: 8, alignItems: 'center' }}>
                    <h3 style={{ fontSize: '0.95rem', fontWeight: 600 }}>How should we notify you?</h3>
                    {prefs.paused ? <Badge tone="warning">Paused</Badge> : null}
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => {
                      const nextPaused = !Boolean(prefs.paused);
                      setPrefs({ ...prefs, paused: nextPaused });
                    }}
                  >
                    {prefs.paused ? 'Resume job emails' : 'Pause job emails'}
                  </Button>
                </div>
                <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  Only your qualified personalized job recommendations use this schedule. Account verification and security emails continue independently as usual.
                </p>
                <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap' }}>
                  {(
                    [
                      ['INSTANT', 'Instant Alerts'],
                      ['DAILY_DIGEST', 'Daily Digest'],
                      ['CUSTOM_SCHEDULE', 'Custom Schedule'],
                      ['HYBRID', 'Hybrid'],
                      ['EMAIL_DISABLED', 'Disabled'],
                    ] as [EmailDeliveryMode, string][]
                  ).map(([id, label]) => (
                    <Button
                      key={id}
                      variant={deliveryMode === id ? 'primary' : 'secondary'}
                      size="sm"
                      onClick={() => {
                        setDeliveryMode(id);
                        setPrefs({
                          ...prefs,
                          emailEnabled: id !== 'EMAIL_DISABLED',
                          immediateEnabled: id === 'INSTANT' || id === 'HYBRID',
                        });
                      }}
                    >
                      {label}
                    </Button>
                  ))}
                </div>

                {(deliveryMode === 'DAILY_DIGEST' || deliveryMode === 'CUSTOM_SCHEDULE' || deliveryMode === 'HYBRID') ? (
                  <div className="jp-stack" style={{ gap: 10, marginTop: 6, padding: 14, borderRadius: 'var(--radius-md)', background: 'var(--surface-elevated)', border: '1px solid var(--border-subtle)' }}>
                    {deliveryMode !== 'DAILY_DIGEST' ? (
                      <>
                        <div className="jp-row-between" style={{ gap: 8, flexWrap: 'wrap' }}>
                          <span style={{ fontSize: 'var(--text-label)', fontWeight: 600 }}>Delivery days</span>
                          <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                            <Button variant="ghost" size="sm" onClick={() => setSelectedDays(applyDayPreset('EVERY_DAY'))}>Every day</Button>
                            <Button variant="ghost" size="sm" onClick={() => setSelectedDays(applyDayPreset('WEEKDAYS'))}>Weekdays</Button>
                            <Button variant="ghost" size="sm" onClick={() => setSelectedDays(applyDayPreset('WEEKENDS'))}>Weekends</Button>
                          </div>
                        </div>
                        <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                          {ALL_DAYS.map((day) => {
                            const active = selectedDays.includes(day);
                            return (
                              <Button
                                key={day}
                                variant={active ? 'accent' : 'secondary'}
                                size="sm"
                                onClick={() =>
                                  setSelectedDays((prev) =>
                                    prev.includes(day) ? prev.filter((d) => d !== day) : [...prev, day]
                                  )
                                }
                              >
                                {day}
                              </Button>
                            );
                          })}
                        </div>
                      </>
                    ) : null}

                    <div className="jp-row-between" style={{ gap: 12, flexWrap: 'wrap', alignItems: 'center' }}>
                      <span style={{ fontSize: 'var(--text-label)', fontWeight: 600 }}>Delivery time ({prefs.timezone})</span>
                      <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap' }}>
                        {deliveryTimes.map((t, idx) => (
                          <div key={idx} className="jp-row" style={{ gap: 4 }}>
                            <input
                              type="time"
                              className="jp-input"
                              style={{ width: 124 }}
                              value={t}
                              aria-label={`Delivery time slot ${idx + 1}`}
                              onChange={(e) =>
                                setDeliveryTimes((prev) => prev.map((v, i) => (i === idx ? e.target.value : v)))
                              }
                            />
                            {deliveryTimes.length > 1 ? (
                              <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => setDeliveryTimes((prev) => prev.filter((_, i) => i !== idx))}
                              >
                                Remove
                              </Button>
                            ) : null}
                          </div>
                        ))}
                        {deliveryTimes.length < 2 ? (
                          <Button
                            variant="secondary"
                            size="sm"
                            onClick={() => setDeliveryTimes((prev) => [...prev, prev.includes('18:00') ? '12:00' : '18:00'])}
                          >
                            + Add time
                          </Button>
                        ) : null}
                      </div>
                    </div>

                    <div className="jp-row-between" style={{ gap: 12, flexWrap: 'wrap', alignItems: 'center' }}>
                      <span style={{ fontSize: 'var(--text-label)', fontWeight: 600 }}>Recommendations per email</span>
                      <div className="jp-row" style={{ gap: 6 }}>
                        {([3, 5, 10] as const).map((n) => (
                          <Button
                            key={n}
                            variant={digestSize === n ? 'accent' : 'secondary'}
                            size="sm"
                            onClick={() => setDigestSize(n)}
                          >
                            Top {n}
                          </Button>
                        ))}
                      </div>
                    </div>

                    <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)', marginTop: 2 }}>
                      Preview: <strong>{formatScheduleSummary(deliveryMode, selectedDays, deliveryTimes, prefs.timezone)}</strong>
                      {' '}Up to {digestSize} qualified recommendations per digest.
                      {prefs.nextExecutionLabel ? ` Next scheduled: ${prefs.nextExecutionLabel}.` : ''}
                    </p>
                    {scheduleValidation.quietHoursConflict ? (
                      <p style={{ fontSize: 'var(--text-label)', color: 'var(--accent-warning)' }}>
                        Warning: One of your selected delivery times falls inside your quiet hours window.
                      </p>
                    ) : null}
                    {scheduleValidation.errors.map((err) => (
                      <p key={err} style={{ fontSize: 'var(--text-label)', color: 'var(--accent-negative)' }}>{err}</p>
                    ))}
                  </div>
                ) : null}
              </section>

              <section className="jp-stack" style={{ gap: 10, paddingTop: 14, borderTop: '1px solid var(--border-subtle)' }}>
                <h3 style={{ fontSize: '0.95rem', fontWeight: 600 }}>Match Quality Threshold</h3>
                <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  Only qualified recommendations meeting or exceeding this score generate job alerts.
                </p>
                <MatchScoreSlider
                  value={prefs.minMatchScore}
                  onChange={(val) => setPrefs({ ...prefs, minMatchScore: val })}
                />
              </section>

              <section className="jp-stack" style={{ gap: 12, paddingTop: 14, borderTop: '1px solid var(--border-subtle)' }}>
                <h3 style={{ fontSize: '0.95rem', fontWeight: 600 }}>Quiet Hours &amp; Timezone</h3>
                <div className="jp-field">
                  <label htmlFor="notif-tz" className="jp-field__label">IANA Timezone</label>
                  <input
                    id="notif-tz"
                    className="jp-input"
                    value={prefs.timezone}
                    onChange={(e) => setPrefs({ ...prefs, timezone: e.target.value })}
                    placeholder="Asia/Kolkata"
                  />
                </div>
                <div className="jp-form-grid-2" style={{ gap: 12 }}>
                  <div className="jp-field">
                    <label htmlFor="notif-qh-start" className="jp-field__label">Start (HH:MM)</label>
                    <input
                      id="notif-qh-start"
                      type="time"
                      className="jp-input"
                      value={prefs.quietHoursStart ? prefs.quietHoursStart.slice(0, 5) : ''}
                      onChange={(e) => setPrefs({ ...prefs, quietHoursStart: e.target.value || null })}
                    />
                  </div>
                  <div className="jp-field">
                    <label htmlFor="notif-qh-end" className="jp-field__label">End (HH:MM)</label>
                    <input
                      id="notif-qh-end"
                      type="time"
                      className="jp-input"
                      value={prefs.quietHoursEnd ? prefs.quietHoursEnd.slice(0, 5) : ''}
                      onChange={(e) => setPrefs({ ...prefs, quietHoursEnd: e.target.value || null })}
                    />
                  </div>
                </div>
                <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                  {describeQuietHours(prefs.quietHoursStart, prefs.quietHoursEnd)}
                </p>
              </section>

              <div className="jp-row-between" style={{ paddingTop: 16, borderTop: '1px solid var(--border-subtle)', flexWrap: 'wrap', gap: 10 }}>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => setPrefs({ ...DEFAULT_PREFS })}
                >
                  Restore defaults
                </Button>
                <div className="jp-row" style={{ gap: 8 }}>
                  {isDirty && savedPrefsSnapshot ? (
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => {
                        setPrefs(savedPrefsSnapshot);
                        if (savedPrefsSnapshot.deliveryMode) {
                          setDeliveryMode(savedPrefsSnapshot.deliveryMode as EmailDeliveryMode);
                        }
                        if (savedPrefsSnapshot.selectedDays?.length) {
                          setSelectedDays(savedPrefsSnapshot.selectedDays as DayCode[]);
                        }
                        if (savedPrefsSnapshot.deliveryTimes?.length) {
                          setDeliveryTimes(savedPrefsSnapshot.deliveryTimes);
                        }
                        if (
                          savedPrefsSnapshot.digestSize === 3 ||
                          savedPrefsSnapshot.digestSize === 5 ||
                          savedPrefsSnapshot.digestSize === 10
                        ) {
                          setDigestSize(savedPrefsSnapshot.digestSize);
                        }
                      }}
                    >
                      Cancel
                    </Button>
                  ) : null}
                  <Button
                    variant="primary"
                    size="sm"
                    loading={prefsSaving}
                    disabled={prefsSaving || !isDirty}
                    onClick={handleSavePrefs}
                  >
                    Save preferences
                  </Button>
                </div>
              </div>
            </div>
          ) : null}
        </div>
      ) : (
        <>
          {/* Today's Career Briefing */}
          {briefingHasData && summary ? (
            <section
              className="jp-card"
              style={{
                padding: '16px 20px',
                marginBottom: 18,
                background: 'linear-gradient(135deg, rgba(10,132,255,0.08), rgba(17,17,19,0.9))',
                borderColor: 'rgba(10,132,255,0.22)',
              }}
            >
              <div className="jp-row-between" style={{ gap: 16, flexWrap: 'wrap' }}>
                <div>
                  <p style={{ fontSize: '0.78rem', fontWeight: 600, color: 'var(--accent-primary)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>
                    Your career briefing
                  </p>
                  <div className="jp-row" style={{ gap: 14, flexWrap: 'wrap', marginTop: 6, fontSize: 'var(--text-support)' }}>
                    {summary.exceptionalCount > 0 ? (
                      <span className="jp-tabular"><strong>{summary.exceptionalCount}</strong> exceptional match{summary.exceptionalCount === 1 ? '' : 'es'}</span>
                    ) : null}
                    {summary.strongCount > 0 ? (
                      <span className="jp-tabular"><strong>{summary.strongCount}</strong> strong match{summary.strongCount === 1 ? '' : 'es'}</span>
                    ) : null}
                    {summary.goodCount > 0 ? (
                      <span className="jp-tabular"><strong>{summary.goodCount}</strong> good match{summary.goodCount === 1 ? '' : 'es'}</span>
                    ) : null}
                    {summary.careerUpdatesCount > 0 ? (
                      <span className="jp-tabular"><strong>{summary.careerUpdatesCount}</strong> career update{summary.careerUpdatesCount === 1 ? '' : 's'}</span>
                    ) : null}
                  </div>
                </div>
                <Button variant="primary" size="sm" onClick={onNavigateRecommended}>
                  Explore best matches
                </Button>
              </div>
            </section>
          ) : null}

          {/* Top Opportunity Spotlight */}
          {spotlight && spotlight.payload ? (
            <section className="jp-card jp-card--elevated" style={{ padding: 20, marginBottom: 18 }}>
              <div className="jp-row-between" style={{ gap: 16, alignItems: 'flex-start', flexWrap: 'wrap' }}>
                <div style={{ minWidth: 0, flex: '1 1 280px' }}>
                  <Badge tone="positive">Top opportunity spotlight</Badge>
                  <h3 style={{ fontSize: '1.15rem', fontWeight: 600, marginTop: 8, color: 'var(--text-primary)' }}>
                    {spotlight.payload.jobTitle || spotlight.title}
                  </h3>
                  <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', marginTop: 2 }}>
                    {spotlight.payload.companyName || 'Company'}
                    {spotlight.payload.location ? ` · ${spotlight.payload.location}` : ''}
                    {spotlight.payload.workMode && spotlight.payload.workMode !== 'UNSPECIFIED'
                      ? ` · ${spotlight.payload.workMode}`
                      : ''}
                  </p>
                  {spotlight.payload.matchedSkills?.length ? (
                    <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap', marginTop: 10 }}>
                      {spotlight.payload.matchedSkills.slice(0, 4).map((s) => (
                        <Badge key={s} tone="positive">{s}</Badge>
                      ))}
                      {(spotlight.payload.missingRequiredSkills ?? []).slice(0, 2).map((s) => (
                        <Badge key={s} tone="warning">Missing: {s}</Badge>
                      ))}
                    </div>
                  ) : null}
                  <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap', marginTop: 14 }}>
                    <Button variant="secondary" size="sm" onClick={() => void handleOpenItem(spotlight)}>
                      View match details
                    </Button>
                    {spotlight.jobId ? (
                      <Button variant="ghost" size="sm" onClick={() => onAnalyzeJob(spotlight.jobId!)}>
                        Analyze resume
                      </Button>
                    ) : null}
                    {isSafeHttpUrl(spotlight.payload.applicationUrl) ? (
                      <a
                        href={spotlight.payload.applicationUrl!}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="jp-btn jp-btn--primary jp-btn--sm"
                      >
                        Official posting <ArrowUpRightIcon size={13} />
                      </a>
                    ) : null}
                  </div>
                </div>
                {spotlight.payload.matchScore != null ? (
                  <MatchRing score={Number(spotlight.payload.matchScore)} size={74} />
                ) : null}
              </div>
            </section>
          ) : null}

          {/* Controls */}
          <div className="jp-card" style={{ padding: 14, marginBottom: 18 }}>
            <div className="jp-row-between" style={{ gap: 12, flexWrap: 'wrap' }}>
              <SegmentedControl
                label="Notification category"
                value={category}
                onChange={(next) => {
                  setCategory(next);
                  setPage(0);
                }}
                options={[
                  { value: 'ALL', label: 'All Updates' },
                  { value: 'BEST_MATCHES', label: 'Best Matches' },
                  { value: 'CAREER_UPDATES', label: 'Career' },
                  { value: 'ACCOUNT_SECURITY', label: 'Security' },
                ]}
              />
              <SegmentedControl
                label="Read filter"
                value={readFilter}
                onChange={(next) => {
                  setReadFilter(next);
                  setPage(0);
                }}
                options={[
                  { value: 'all', label: 'All' },
                  { value: 'unread', label: 'Unread' },
                  { value: 'read', label: 'Read' },
                ]}
              />
            </div>
            <div className="jp-input-wrap" style={{ marginTop: 12 }}>
              <span className="jp-input-icon"><SearchIcon size={15} /></span>
              <input
                className="jp-input jp-input--with-icon"
                placeholder="Search notifications by title, company, or message"
                aria-label="Search notifications"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
            </div>
          </div>

          {/* Grouped List */}
          {error ? (
            <ErrorState title="Could not load notifications" description={error} onRetry={loadFeed} />
          ) : loading ? (
            <div className="jp-stack" style={{ gap: 10 }}>
              {[0, 1, 2].map((i) => (
                <div key={i} className="jp-card jp-stack" style={{ padding: 16 }}>
                  <Skeleton width="55%" height={16} />
                  <Skeleton width="35%" height={12} />
                </div>
              ))}
            </div>
          ) : items.length === 0 ? (
            query || category !== 'ALL' || readFilter !== 'all' ? (
              <EmptyState
                title="No notifications match your filters"
                description="Try clearing your search or switching category tabs."
                actionLabel="Clear filters"
                onAction={() => {
                  setQuery('');
                  setDebouncedQuery('');
                  setCategory('ALL');
                  setReadFilter('all');
                  setPage(0);
                }}
              />
            ) : summary && !summary.inAppEnabled ? (
              <EmptyState
                title="In-app notifications are disabled"
                description="Enable in-app notifications in Preferences to view your personalized job alerts here."
                actionLabel="Open preferences"
                onAction={() => setView('preferences')}
              />
            ) : summary && (summary.qualifiedMatchesWithoutNotification ?? 0) > 0 ? (
              <EmptyState
                title={`${summary.qualifiedMatchesWithoutNotification} qualified recommendation${summary.qualifiedMatchesWithoutNotification === 1 ? '' : 's'} ready to sync`}
                description={
                  summary.orchestrationEnabled
                    ? 'Your qualified matches are waiting for the next notification sync cycle. You can sync them into your inbox right now without sending emails.'
                    : 'Automatic notification sync is currently disabled on this server. Click below to sync your qualified recommendations into your in-app inbox (no emails sent).'
                }
                actionLabel={reconciling ? 'Syncing…' : 'Sync notifications'}
                onAction={() => void handleSyncNotifications()}
              />
            ) : summary && !summary.orchestrationEnabled ? (
              <EmptyState
                title="Notification automation is disabled on this server"
                description="No qualified recommendations are waiting to sync yet. Evaluate openings in Recommended Jobs or enable notification orchestration when ready."
                actionLabel="Open Recommended Jobs"
                onAction={onNavigateRecommended}
              />
            ) : (
              <EmptyState
                title="No qualified notifications yet"
                description="Only qualified personalized recommendations generate job alerts. Run Find My Matches in Recommended Jobs to evaluate openings."
                actionLabel="Open Recommended Jobs"
                onAction={onNavigateRecommended}
              />
            )
          ) : (
            <div className="jp-stack" style={{ gap: 16 }}>
              {groups.map((group) => {
                const isCollapsed = collapsedBuckets.has(group.bucket);
                return (
                  <section key={group.bucket} className="jp-stack" style={{ gap: 8 }}>
                    <button
                      type="button"
                      onClick={() => toggleBucket(group.bucket)}
                      aria-expanded={!isCollapsed}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        background: 'transparent',
                        border: 'none',
                        padding: '4px 2px',
                        cursor: 'pointer',
                        color: 'var(--text-secondary)',
                        fontSize: '0.78rem',
                        fontWeight: 600,
                        letterSpacing: '0.03em',
                        textTransform: 'uppercase',
                      }}
                    >
                      <span>
                        {group.bucket} ({group.items.length})
                        {group.unreadCount > 0 ? ` · ${group.unreadCount} unread` : ''}
                      </span>
                      <span>{isCollapsed ? 'Expand' : 'Collapse'}</span>
                    </button>

                    {!isCollapsed ? (
                      <div className="jp-card" style={{ padding: 0, overflow: 'hidden' }}>
                        {clusterNotificationsInBucket(group.items).map((cluster, cIdx) => {
                          if (!cluster.isCluster) {
                            const item = cluster.items[0]!;
                            const score = item.payload?.matchScore ?? null;
                            const priority = classifyNotificationPriority(score);
                            return (
                              <button
                                key={item.id}
                                type="button"
                                onClick={() => void handleOpenItem(item)}
                                style={{
                                  width: '100%',
                                  textAlign: 'left',
                                  border: 'none',
                                  borderTop: cIdx === 0 ? 'none' : '1px solid var(--border-subtle)',
                                  background: item.read ? 'transparent' : 'rgba(10, 132, 255, 0.05)',
                                  padding: '14px 18px',
                                  cursor: 'pointer',
                                  display: 'flex',
                                  justifyContent: 'space-between',
                                  alignItems: 'center',
                                  gap: 14,
                                }}
                              >
                                <div style={{ minWidth: 0 }}>
                                  <div className="jp-row" style={{ gap: 8, alignItems: 'center' }}>
                                    {!item.read ? (
                                      <span
                                        aria-label="Unread"
                                        style={{
                                          width: 7,
                                          height: 7,
                                          borderRadius: 99,
                                          background: 'var(--accent-primary)',
                                          flexShrink: 0,
                                        }}
                                      />
                                    ) : null}
                                    <strong style={{ fontSize: '0.92rem', fontWeight: item.read ? 500 : 600, color: 'var(--text-primary)' }}>
                                      {item.payload?.jobTitle || item.title}
                                    </strong>
                                  </div>
                                  <p style={{ marginTop: 3, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                                    {item.payload?.companyName ? `${item.payload.companyName} · ` : ''}
                                    {item.payload?.location ? `${item.payload.location} · ` : ''}
                                    {item.body}
                                  </p>
                                </div>

                                <div style={{ display: 'flex', alignItems: 'center', gap: 10, flexShrink: 0 }}>
                                  {score != null ? (
                                    <Badge tone={priority.tone}>{Math.round(Number(score))}%</Badge>
                                  ) : null}
                                  <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                                    {formatRelativeNotificationTime(item.createdAt)}
                                  </span>
                                </div>
                              </button>
                            );
                          }

                          const isExpanded = expandedClusters.has(`${group.bucket}-${cluster.key}`);
                          const bestPriority = classifyNotificationPriority(cluster.highestScore);
                          return (
                            <div
                              key={cluster.key}
                              style={{ borderTop: cIdx === 0 ? 'none' : '1px solid var(--border-subtle)' }}
                            >
                              <button
                                type="button"
                                aria-expanded={isExpanded}
                                onClick={() => toggleCluster(`${group.bucket}-${cluster.key}`)}
                                style={{
                                  width: '100%',
                                  textAlign: 'left',
                                  border: 'none',
                                  background: cluster.unreadCount > 0 ? 'rgba(10, 132, 255, 0.06)' : 'transparent',
                                  padding: '14px 18px',
                                  cursor: 'pointer',
                                  display: 'flex',
                                  justifyContent: 'space-between',
                                  alignItems: 'center',
                                  gap: 14,
                                }}
                              >
                                <div style={{ minWidth: 0 }}>
                                  <div className="jp-row" style={{ gap: 8, alignItems: 'center' }}>
                                    {cluster.unreadCount > 0 ? (
                                      <span
                                        aria-label={`${cluster.unreadCount} unread`}
                                        style={{
                                          width: 7,
                                          height: 7,
                                          borderRadius: 99,
                                          background: 'var(--accent-primary)',
                                          flexShrink: 0,
                                        }}
                                      />
                                    ) : null}
                                    <strong style={{ fontSize: '0.92rem', color: 'var(--text-primary)' }}>
                                      {cluster.label}
                                    </strong>
                                  </div>
                                  <p style={{ marginTop: 3, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                                    {cluster.companyName} · {cluster.items.length} recommended openings
                                    {cluster.unreadCount > 0 ? ` · ${cluster.unreadCount} unread` : ''}
                                  </p>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', gap: 10, flexShrink: 0 }}>
                                  {cluster.highestScore != null ? (
                                    <Badge tone={bestPriority.tone}>Best: {Math.round(cluster.highestScore)}%</Badge>
                                  ) : null}
                                  <span style={{ fontSize: '0.75rem', color: 'var(--accent-primary)' }}>
                                    {isExpanded ? 'Hide' : 'Expand'}
                                  </span>
                                </div>
                              </button>

                              {isExpanded ? (
                                <div style={{ background: 'rgba(255,255,255,0.02)', borderTop: '1px solid var(--border-subtle)' }}>
                                  {cluster.items.map((item) => {
                                    const score = item.payload?.matchScore ?? null;
                                    const priority = classifyNotificationPriority(score);
                                    return (
                                      <button
                                        key={item.id}
                                        type="button"
                                        onClick={() => void handleOpenItem(item)}
                                        style={{
                                          width: '100%',
                                          textAlign: 'left',
                                          border: 'none',
                                          borderTop: '1px solid var(--border-subtle)',
                                          background: 'transparent',
                                          padding: '11px 18px 11px 36px',
                                          cursor: 'pointer',
                                          display: 'flex',
                                          justifyContent: 'space-between',
                                          alignItems: 'center',
                                          gap: 12,
                                        }}
                                      >
                                        <div style={{ minWidth: 0 }}>
                                          <div style={{ fontSize: '0.86rem', fontWeight: item.read ? 400 : 600, color: 'var(--text-primary)' }}>
                                            {item.payload?.jobTitle || item.title}
                                          </div>
                                          <div style={{ fontSize: '0.75rem', color: 'var(--text-secondary)', marginTop: 2 }}>
                                            {item.payload?.location || 'Location unspecified'}
                                          </div>
                                        </div>
                                        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
                                          {score != null ? <Badge tone={priority.tone}>{Math.round(Number(score))}%</Badge> : null}
                                          <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                                            {formatRelativeNotificationTime(item.createdAt)}
                                          </span>
                                        </div>
                                      </button>
                                    );
                                  })}
                                </div>
                              ) : null}
                            </div>
                          );
                        })}
                      </div>
                    ) : null}
                  </section>
                );
              })}

              <div className="jp-row-between" style={{ marginTop: 4, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                <span className="jp-tabular">{totalElements} total notification{totalElements === 1 ? '' : 's'}</span>
                <Pagination page={page + 1} totalPages={totalPages} onChange={(p) => setPage(p - 1)} />
              </div>
            </div>
          )}

          {/* Detail Modal */}
          {selected ? (
            <div
              role="dialog"
              aria-modal="true"
              aria-label="Notification details"
              style={{
                position: 'fixed',
                inset: 0,
                background: 'rgba(0,0,0,0.68)',
                zIndex: 100,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                padding: 16,
              }}
              onClick={() => setSelected(null)}
            >
              <div
                className="jp-card jp-card--elevated"
                style={{ width: 'min(560px, 100%)', maxHeight: '88vh', overflowY: 'auto', padding: 24 }}
                onClick={(e) => e.stopPropagation()}
              >
                <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 12, marginBottom: 14 }}>
                  <div>
                    <h3 style={{ fontSize: '1.15rem', fontWeight: 600, color: 'var(--text-primary)' }}>
                      {selected.payload?.jobTitle || selected.title}
                    </h3>
                    <p style={{ marginTop: 2, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                      {selected.payload?.companyName || ''}
                      {selected.payload?.location ? ` · ${selected.payload.location}` : ''}
                    </p>
                  </div>
                  <Button variant="ghost" size="icon" aria-label="Close details" onClick={() => setSelected(null)}>
                    <CloseIcon size={16} />
                  </Button>
                </div>

                {selected.payload?.matchScore != null ? (
                  <div className="jp-row" style={{ gap: 16, marginBottom: 16, padding: 14, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)', border: '1px solid var(--border-subtle)' }}>
                    <MatchRing score={Number(selected.payload.matchScore)} size={68} />
                    <div>
                      <Badge tone={classifyNotificationPriority(selected.payload.matchScore).tone}>
                        {classifyNotificationPriority(selected.payload.matchScore).label}
                      </Badge>
                      <p style={{ marginTop: 4, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                        Confidence: {selected.payload.confidenceLevel || 'Unknown'}
                        {selected.payload.experienceRequirement ? ` · ${selected.payload.experienceRequirement}` : ''}
                      </p>
                    </div>
                  </div>
                ) : null}

                <section style={{ marginBottom: 16 }}>
                  <h4 style={{ fontSize: '0.82rem', fontWeight: 600, marginBottom: 6 }}>Why you received this</h4>
                  <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)', lineHeight: 1.55 }}>
                    {selected.body}
                  </p>
                </section>

                {selected.payload?.matchedSkills?.length ? (
                  <section style={{ marginBottom: 14 }}>
                    <h4 style={{ fontSize: '0.82rem', fontWeight: 600, marginBottom: 6 }}>Matched skills</h4>
                    <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                      {selected.payload.matchedSkills.map((s) => (
                        <Badge key={s} tone="positive">{s}</Badge>
                      ))}
                    </div>
                  </section>
                ) : null}

                {selected.payload?.missingRequiredSkills?.length ? (
                  <section style={{ marginBottom: 16 }}>
                    <h4 style={{ fontSize: '0.82rem', fontWeight: 600, marginBottom: 6 }}>Missing required skills</h4>
                    <div className="jp-row" style={{ gap: 6, flexWrap: 'wrap' }}>
                      {selected.payload.missingRequiredSkills.map((s) => (
                        <Badge key={s} tone="warning">{s}</Badge>
                      ))}
                    </div>
                  </section>
                ) : null}

                <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap', paddingTop: 14, borderTop: '1px solid var(--border-subtle)' }}>
                  {isSafeHttpUrl(selected.payload?.applicationUrl) ? (
                    <a
                      href={selected.payload!.applicationUrl!}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="jp-btn jp-btn--primary jp-btn--sm"
                    >
                      Open official posting <ArrowUpRightIcon size={13} />
                    </a>
                  ) : null}
                  {selected.jobId ? (
                    <>
                      <Button
                        variant={savedIds.has(selected.jobId) ? 'accent' : 'secondary'}
                        size="sm"
                        loading={busyIds.has(selected.jobId)}
                        onClick={() => void toggleSave(selected.jobId!)}
                      >
                        {savedIds.has(selected.jobId) ? 'Saved' : 'Save job'}
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => {
                          setSelected(null);
                          onAnalyzeJob(selected.jobId!);
                        }}
                      >
                        Analyze resume
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => {
                          setSelected(null);
                          onNavigateApplications();
                        }}
                      >
                        Track application
                      </Button>
                    </>
                  ) : null}
                </div>
              </div>
            </div>
          ) : null}
        </>
      )}
    </div>
  );
}
