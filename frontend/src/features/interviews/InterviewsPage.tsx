import { useCallback, useEffect, useMemo, useState } from 'react';
import { ApiError } from '../../api/client';
import type {
  ApplicationItem,
  InterviewRoundItem,
  OfferItem,
  RecruiterItem,
} from '../../api/models';
import { applicationsApi } from '../../api/services';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, SearchIcon } from '../../components/ui/Icons';
import { Modal } from '../../components/ui/Overlays';
import { Badge, EmptyState, ErrorState, SegmentedControl, Skeleton } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';
import { ApplicationPicker } from './ApplicationPicker';
import {
  ACTIVE_ROUND_STATUSES,
  ASSESSMENT_ROUND_TYPES,
  classifyRoundTiming,
  detectScheduleConflicts,
  formatDateKeyInTimezone,
  isoToDateTimeLocalInput,
  resolveZonedDateTimeInput,
  type DerivedRoundTiming,
} from './interviewScheduleUtils';

type InterviewsTab = 'overview' | 'calendar' | 'assessments' | 'recruiters' | 'offers';
type CalendarMode = 'month' | 'week' | 'agenda';
type CalendarFilterType = 'all' | 'interviews' | 'assessments';

const ROUND_TYPES = [
  { value: 'ONLINE_ASSESSMENT', label: 'Online assessment' },
  { value: 'CODING_ASSESSMENT', label: 'Coding assessment' },
  { value: 'APTITUDE_ASSESSMENT', label: 'Aptitude assessment' },
  { value: 'TECHNICAL_INTERVIEW', label: 'Technical interview' },
  { value: 'MACHINE_CODING', label: 'Machine coding' },
  { value: 'SYSTEM_DESIGN', label: 'System design' },
  { value: 'MANAGERIAL_INTERVIEW', label: 'Managerial round' },
  { value: 'HR_INTERVIEW', label: 'HR interview' },
  { value: 'OTHER', label: 'Other' },
];

const TIMEZONES = ['Asia/Kolkata', 'UTC', 'America/New_York', 'America/Los_Angeles', 'Europe/London', 'Asia/Singapore'];

function isSafeUrl(url?: string | null): boolean {
  if (!url) return false;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' || u.protocol === 'http:';
  } catch {
    return false;
  }
}

function formatDateTime(iso?: string | null, tz?: string): string {
  if (!iso) return 'Time TBD';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return 'Time TBD';
  try {
    return d.toLocaleString(undefined, {
      timeZone: tz || undefined,
      month: 'short',
      day: 'numeric',
      year: 'numeric',
      hour: 'numeric',
      minute: '2-digit',
    });
  } catch {
    return d.toLocaleString(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' });
  }
}

function formatTimeRange(startMs: number, endMs: number, tz?: string): string {
  const fmt = (ms: number) => {
    try {
      return new Date(ms).toLocaleTimeString(undefined, { timeZone: tz || undefined, hour: 'numeric', minute: '2-digit' });
    } catch {
      return new Date(ms).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' });
    }
  };
  return `${fmt(startMs)} – ${fmt(endMs)}`;
}

function formatMoney(value?: number | null, currency?: string | null, suffix = ''): string {
  if (value == null) return 'Not specified';
  const cur = (currency || 'INR').trim().toUpperCase();
  try {
    const locale = cur === 'INR' ? 'en-IN' : undefined;
    const formatted = new Intl.NumberFormat(locale, {
      style: 'currency',
      currency: cur,
      maximumFractionDigits: 0,
    }).format(value);
    return suffix ? `${formatted} ${suffix}` : formatted;
  } catch {
    return `${cur} ${value.toLocaleString()}${suffix ? ` ${suffix}` : ''}`;
  }
}

function timingTone(timing: DerivedRoundTiming): 'positive' | 'warning' | 'negative' | 'accent' | 'neutral' {
  switch (timing) {
    case 'COMPLETED':
    case 'IN_PROGRESS':
      return 'positive';
    case 'STARTING_SOON':
    case 'PAST_AWAITING_UPDATE':
      return 'warning';
    case 'CANCELLED':
      return 'negative';
    case 'UPCOMING':
      return 'accent';
    default:
      return 'neutral';
  }
}

function offerStatusTone(decision?: string | null): 'positive' | 'warning' | 'negative' {
  switch ((decision || 'PENDING').toUpperCase()) {
    case 'ACCEPTED':
      return 'positive';
    case 'DECLINED':
      return 'negative';
    default:
      return 'warning';
  }
}

export function InterviewsPage({
  onNavigateApplications,
  onNotify,
}: {
  onNavigateApplications: () => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const defaultTz = useMemo(() => {
    const detected = Intl.DateTimeFormat().resolvedOptions().timeZone;
    return detected || 'Asia/Kolkata';
  }, []);

  const [nowMs, setNowMs] = useState(() => Date.now());
  const [tab, setTab] = useState<InterviewsTab>('overview');
  const [calMode, setCalMode] = useState<CalendarMode>('month');
  const [calTypeFilter, setCalTypeFilter] = useState<CalendarFilterType>('all');

  const [interviews, setInterviews] = useState<InterviewRoundItem[]>([]);
  const [recruiters, setRecruiters] = useState<RecruiterItem[]>([]);
  const [offers, setOffers] = useState<OfferItem[]>([]);
  const [hasApplications, setHasApplications] = useState<boolean>(true);
  const [appSummaryMap, setAppSummaryMap] = useState<Record<string, ApplicationItem>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Refresh clock every 60s so time-sensitive states update without re-fetching APIs.
  useEffect(() => {
    const id = window.setInterval(() => setNowMs(Date.now()), 60_000);
    return () => window.clearInterval(id);
  }, []);

  // Calendar navigation state
  const [anchorDate, setAnchorDate] = useState(() => new Date());
  const [selectedDay, setSelectedDay] = useState<string>(() => formatDateKeyInTimezone(new Date(), defaultTz));

  // Search / compare state
  const [recQuery, setRecQuery] = useState('');
  const [compareIds, setCompareIds] = useState<string[]>([]);

  // Schedule / Edit / Reschedule modal state (strictly reset on open/close)
  const [schedModalOpen, setSchedModalOpen] = useState(false);
  const [editingRound, setEditingRound] = useState<InterviewRoundItem | null>(null);
  const [isRescheduleMode, setIsRescheduleMode] = useState(false);
  const [schedAppId, setSchedAppId] = useState('');
  const [schedAppLabel, setSchedAppLabel] = useState('');
  const [schedRoundNum, setSchedRoundNum] = useState(1);
  const [schedType, setSchedType] = useState('TECHNICAL_INTERVIEW');
  const [schedTitle, setSchedTitle] = useState('');
  const [schedMode, setSchedMode] = useState('ONLINE');
  const [schedDateTime, setSchedDateTime] = useState('');
  const [schedTimezone, setSchedTimezone] = useState(defaultTz);
  const [schedDuration, setSchedDuration] = useState(60);
  const [schedUrl, setSchedUrl] = useState('');
  const [schedLocation, setSchedLocation] = useState('');
  const [schedInterviewer, setSchedInterviewer] = useState('');
  const [schedNotes, setSchedNotes] = useState('');
  const [schedBusy, setSchedBusy] = useState(false);
  const [allowOverlapConfirmed, setAllowOverlapConfirmed] = useState(false);
  const [selectedAmbiguousUtc, setSelectedAmbiguousUtc] = useState<string>('');

  // Cancel interview modal
  const [cancelTarget, setCancelTarget] = useState<InterviewRoundItem | null>(null);
  const [cancelBusy, setCancelBusy] = useState(false);

  // Complete / feedback modal (strictly isolated per round)
  const [completeTarget, setCompleteTarget] = useState<InterviewRoundItem | null>(null);
  const [feedbackDraft, setFeedbackDraft] = useState('');
  const [resultDraft, setResultDraft] = useState('PASSED');
  const [completeBusy, setCompleteBusy] = useState(false);

  // Recruiter modal
  const [recModalOpen, setRecModalOpen] = useState(false);
  const [recAppId, setRecAppId] = useState('');
  const [recAppLabel, setRecAppLabel] = useState('');
  const [recName, setRecName] = useState('');
  const [recDesignation, setRecDesignation] = useState('');
  const [recCompany, setRecCompany] = useState('');
  const [recEmail, setRecEmail] = useState('');
  const [recPhone, setRecPhone] = useState('');
  const [recProfileUrl, setRecProfileUrl] = useState('');
  const [recNotes, setRecNotes] = useState('');
  const [recBusy, setRecBusy] = useState(false);

  // Offer modal
  const [offerModalOpen, setOfferModalOpen] = useState(false);
  const [offerAppId, setOfferAppId] = useState('');
  const [offerAppLabel, setOfferAppLabel] = useState('');
  const [offerDesignation, setOfferDesignation] = useState('');
  const [offerEmpType, setOfferEmpType] = useState('FULL_TIME');
  const [offerCurrency, setOfferCurrency] = useState('INR');
  const [offerAnnual, setOfferAnnual] = useState('');
  const [offerFixed, setOfferFixed] = useState('');
  const [offerVariable, setOfferVariable] = useState('');
  const [offerStipend, setOfferStipend] = useState('');
  const [offerLocation, setOfferLocation] = useState('');
  const [offerJoiningDate, setOfferJoiningDate] = useState('');
  const [offerDeadline, setOfferDeadline] = useState('');
  const [offerNotes, setOfferNotes] = useState('');
  const [offerBusy, setOfferBusy] = useState(false);

  // Explicit Offer Decision confirmation modal
  const [offerDecisionTarget, setOfferDecisionTarget] = useState<{
    offer: OfferItem;
    decision: 'ACCEPTED' | 'DECLINED';
  } | null>(null);
  const [offerDecisionBusy, setOfferDecisionBusy] = useState(false);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [iv, rec, off, appMeta] = await Promise.all([
        applicationsApi.allInterviews(),
        applicationsApi.allRecruiters(),
        applicationsApi.allOffers(),
        applicationsApi.list({ size: 20, sort: 'updatedAt,desc' }),
      ]);
      setInterviews(iv ?? []);
      setRecruiters(rec ?? []);
      setOffers(off ?? []);
      setHasApplications((appMeta.totalElements ?? 0) > 0);
      const map: Record<string, ApplicationItem> = {};
      for (const a of appMeta.content ?? []) map[a.id] = a;
      setAppSummaryMap(map);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to load interview & career data.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  // Derived time-aware lists (never include past interviews as upcoming!)
  const timedRounds = useMemo(
    () => interviews.map((round) => ({ round, info: classifyRoundTiming(round, nowMs) })),
    [interviews, nowMs]
  );

  const upcomingInterviews = useMemo(
    () =>
      timedRounds
        .filter(({ round, info }) => !ASSESSMENT_ROUND_TYPES.has(round.roundType) && info.isUpcomingOrActive)
        .sort((a, b) => (a.info.startMs ?? Infinity) - (b.info.startMs ?? Infinity)),
    [timedRounds]
  );

  const pastAwaitingInterviews = useMemo(
    () =>
      timedRounds
        .filter(({ round, info }) => !ASSESSMENT_ROUND_TYPES.has(round.roundType) && info.timing === 'PAST_AWAITING_UPDATE')
        .sort((a, b) => (b.info.startMs ?? 0) - (a.info.startMs ?? 0)),
    [timedRounds]
  );

  const nextSpotlight = upcomingInterviews[0] ?? null;
  const assessments = useMemo(() => timedRounds.filter(({ round }) => ASSESSMENT_ROUND_TYPES.has(round.roundType)), [timedRounds]);
  const pendingAssessmentsCount = assessments.filter(({ info }) => info.isUpcomingOrActive).length;
  const completedCount = timedRounds.filter(({ info }) => info.timing === 'COMPLETED').length;
  const pendingOffersCount = offers.filter((o) => !o.decision || o.decision === 'PENDING').length;

  // Full timezone resolution supporting VALID, AMBIGUOUS, NONEXISTENT, INVALID_TIMEZONE, INVALID_INPUT
  const scheduleTimeResolution = useMemo(() => {
    if (!schedModalOpen || !schedDateTime) return null;
    return resolveZonedDateTimeInput(schedDateTime, schedTimezone);
  }, [schedModalOpen, schedDateTime, schedTimezone]);

  const effectiveScheduledUtc = useMemo(() => {
    if (!scheduleTimeResolution) return null;
    if (scheduleTimeResolution.status === 'VALID') return scheduleTimeResolution.utcIso;
    if (scheduleTimeResolution.status === 'AMBIGUOUS' && selectedAmbiguousUtc) {
      return scheduleTimeResolution.candidates.some((c) => c.utcIso === selectedAmbiguousUtc)
        ? selectedAmbiguousUtc
        : null;
    }
    return null;
  }, [scheduleTimeResolution, selectedAmbiguousUtc]);

  // Live scheduling conflict check for Schedule / Reschedule modal
  const proposedConflicts = useMemo(() => {
    if (!schedModalOpen || !effectiveScheduledUtc) return [];
    return detectScheduleConflicts(
      interviews,
      new Date(effectiveScheduledUtc).getTime(),
      Number(schedDuration) || 0,
      editingRound?.id ?? null
    );
  }, [schedModalOpen, effectiveScheduledUtc, schedDuration, interviews, editingRound]);

  // Reset modal forms strictly per action/record
  const openCreateSchedule = (defaultType = 'TECHNICAL_INTERVIEW') => {
    setEditingRound(null);
    setIsRescheduleMode(false);
    setSchedAppId('');
    setSchedAppLabel('');
    setSchedRoundNum(1);
    setSchedType(defaultType);
    setSchedTitle('');
    setSchedMode('ONLINE');
    setSchedDateTime('');
    setSchedTimezone(defaultTz);
    setSchedDuration(60);
    setSchedUrl('');
    setSchedLocation('');
    setSchedInterviewer('');
    setSchedNotes('');
    setAllowOverlapConfirmed(false);
    setSelectedAmbiguousUtc('');
    setSchedModalOpen(true);
  };

  const openEditOrReschedule = (round: InterviewRoundItem, reschedule: boolean) => {
    const tz = round.timezone || defaultTz;
    setEditingRound(round);
    setIsRescheduleMode(reschedule);
    setSchedAppId(round.applicationId);
    setSchedAppLabel(`${round.companyName || 'Employer'} — ${round.jobTitle || 'Role'}`);
    setSchedRoundNum(round.roundNumber);
    setSchedType(round.roundType);
    setSchedTitle(round.title);
    setSchedMode(round.mode);
    setSchedTimezone(tz);
    setSchedDateTime(isoToDateTimeLocalInput(round.scheduledAt, tz));
    setSchedDuration(round.durationMinutes ?? 60);
    setSchedUrl(round.meetingUrl ?? '');
    setSchedLocation(round.location ?? '');
    setSchedInterviewer(round.interviewerName ?? '');
    setSchedNotes(round.preparationNotes ?? '');
    setAllowOverlapConfirmed(false);
    setSelectedAmbiguousUtc('');
    setSchedModalOpen(true);
  };

  const openCompleteModal = (round: InterviewRoundItem) => {
    // Always initialize freshly from the target round to prevent feedback draft leakage.
    setCompleteTarget(round);
    setFeedbackDraft(round.feedback ?? '');
    setResultDraft(round.result ?? 'PASSED');
  };

  const closeCompleteModal = () => {
    setCompleteTarget(null);
    setFeedbackDraft('');
    setResultDraft('PASSED');
  };

  const openRecruiterModal = () => {
    setRecAppId('');
    setRecAppLabel('');
    setRecName('');
    setRecDesignation('');
    setRecCompany('');
    setRecEmail('');
    setRecPhone('');
    setRecProfileUrl('');
    setRecNotes('');
    setRecModalOpen(true);
  };

  const openOfferModal = () => {
    setOfferAppId('');
    setOfferAppLabel('');
    setOfferDesignation('');
    setOfferEmpType('FULL_TIME');
    setOfferCurrency('INR');
    setOfferAnnual('');
    setOfferFixed('');
    setOfferVariable('');
    setOfferStipend('');
    setOfferLocation('');
    setOfferJoiningDate('');
    setOfferDeadline('');
    setOfferNotes('');
    setOfferModalOpen(true);
  };

  const handleSaveSchedule = async () => {
    if (!schedAppId || !schedTitle.trim() || schedBusy) return;
    if (schedDateTime && !effectiveScheduledUtc) {
      if (scheduleTimeResolution?.status === 'AMBIGUOUS') {
        onNotify('Select which UTC occurrence you mean for this daylight-saving overlap time.', 'warning');
      } else if (scheduleTimeResolution?.status === 'NONEXISTENT') {
        onNotify('This local time does not exist because of daylight-saving time. Choose another time.', 'negative');
      } else {
        onNotify('Enter a valid date, time, and timezone.', 'negative');
      }
      return;
    }
    if (proposedConflicts.length > 0 && !allowOverlapConfirmed) {
      onNotify('Scheduling conflict detected. Review warning or confirm overlap before saving.', 'warning');
      return;
    }
    setSchedBusy(true);
    try {
      const scheduledIso = effectiveScheduledUtc;
      if (editingRound) {
        await applicationsApi.updateInterview(editingRound.applicationId, editingRound.id, {
          status: isRescheduleMode ? 'RESCHEDULED' : editingRound.status,
          mode: schedMode,
          scheduledAt: scheduledIso,
          timezone: schedTimezone,
          durationMinutes: Number(schedDuration) || null,
          meetingUrl: schedUrl.trim() || null,
          location: schedLocation.trim() || null,
          interviewerName: schedInterviewer.trim() || null,
          preparationNotes: schedNotes.trim() || null,
        });
        onNotify(isRescheduleMode ? 'Interview rescheduled.' : 'Interview updated.', 'positive');
      } else {
        await applicationsApi.createInterview(schedAppId, {
          roundNumber: Math.max(1, Number(schedRoundNum) || 1),
          roundType: schedType,
          title: schedTitle.trim(),
          mode: schedMode,
          scheduledAt: scheduledIso,
          timezone: schedTimezone,
          durationMinutes: Number(schedDuration) || 60,
          meetingUrl: schedUrl.trim() || null,
          location: schedLocation.trim() || null,
          interviewerName: schedInterviewer.trim() || null,
          preparationNotes: schedNotes.trim() || null,
        });
        onNotify('Round scheduled.', 'positive');
      }
      setSchedModalOpen(false);
      setEditingRound(null);
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to save schedule.', 'negative');
    } finally {
      setSchedBusy(false);
    }
  };

  const handleConfirmCancel = async () => {
    if (!cancelTarget || cancelBusy) return;
    setCancelBusy(true);
    try {
      await applicationsApi.updateInterview(cancelTarget.applicationId, cancelTarget.id, { status: 'CANCELLED' });
      setCancelTarget(null);
      onNotify('Interview cancelled.', 'default');
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not cancel interview.', 'negative');
    } finally {
      setCancelBusy(false);
    }
  };

  const handleCompleteSubmit = async () => {
    if (!completeTarget || completeBusy) return;
    setCompleteBusy(true);
    try {
      await applicationsApi.updateInterview(completeTarget.applicationId, completeTarget.id, {
        status: 'COMPLETED',
        completedAt: new Date().toISOString(),
        feedback: feedbackDraft.trim() || null,
        result: resultDraft || null,
      });
      closeCompleteModal();
      onNotify('Round marked as completed.', 'positive');
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to complete round.', 'negative');
    } finally {
      setCompleteBusy(false);
    }
  };

  const handleRecruiterSubmit = async () => {
    if (!recAppId || !recName.trim() || recBusy) return;
    setRecBusy(true);
    try {
      await applicationsApi.upsertRecruiter(recAppId, {
        name: recName.trim(),
        designation: recDesignation.trim() || null,
        company: recCompany.trim() || null,
        email: recEmail.trim() || null,
        phoneNumber: recPhone.trim() || null,
        profileUrl: recProfileUrl.trim() || null,
        notes: recNotes.trim() || null,
      });
      setRecModalOpen(false);
      onNotify('Recruiter contact saved.', 'positive');
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not save recruiter contact.', 'negative');
    } finally {
      setRecBusy(false);
    }
  };

  const handleOfferSubmit = async () => {
    if (!offerAppId || offerBusy) return;
    setOfferBusy(true);
    try {
      await applicationsApi.upsertOffer(offerAppId, {
        receivedDate: formatDateKeyInTimezone(new Date(), defaultTz),
        offeredDesignation: offerDesignation.trim() || null,
        employmentType: offerEmpType,
        currency: offerCurrency,
        annualCompensation: offerAnnual ? Number(offerAnnual) : null,
        fixedCompensation: offerFixed ? Number(offerFixed) : null,
        variableComp: offerVariable ? Number(offerVariable) : null,
        internshipStipend: offerStipend ? Number(offerStipend) : null,
        workLocation: offerLocation.trim() || null,
        joiningDate: offerJoiningDate || null,
        responseDeadline: offerDeadline || null,
        notes: offerNotes.trim() || null,
      });
      setOfferModalOpen(false);
      onNotify('Offer recorded.', 'positive');
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not save offer.', 'negative');
    } finally {
      setOfferBusy(false);
    }
  };

  const handleConfirmOfferDecision = async () => {
    if (!offerDecisionTarget || offerDecisionBusy) return;
    setOfferDecisionBusy(true);
    try {
      await applicationsApi.upsertOffer(offerDecisionTarget.offer.applicationId, {
        decision: offerDecisionTarget.decision,
        decisionDate: formatDateKeyInTimezone(new Date(), defaultTz),
      });
      onNotify(`Offer recorded as ${offerDecisionTarget.decision.toLowerCase()}.`, 'positive');
      setOfferDecisionTarget(null);
      void loadAll();
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Could not record offer decision.', 'negative');
    } finally {
      setOfferDecisionBusy(false);
    }
  };

  const toggleCompare = (id: string) => {
    setCompareIds((prev) => {
      if (prev.includes(id)) return prev.filter((x) => x !== id);
      if (prev.length >= 3) {
        onNotify('Select up to 3 offers to compare side by side.', 'warning');
        return prev;
      }
      return [...prev, id];
    });
  };

  // Filtered calendar events
  const calendarRounds = useMemo(
    () =>
      timedRounds.filter(({ round }) => {
        if (calTypeFilter === 'interviews') return !ASSESSMENT_ROUND_TYPES.has(round.roundType);
        if (calTypeFilter === 'assessments') return ASSESSMENT_ROUND_TYPES.has(round.roundType);
        return true;
      }),
    [timedRounds, calTypeFilter]
  );

  const eventsByDay = useMemo(() => {
    const map: Record<string, typeof calendarRounds> = {};
    for (const item of calendarRounds) {
      if (!item.info.startMs) continue;
      const key = formatDateKeyInTimezone(new Date(item.info.startMs), defaultTz);
      if (!map[key]) map[key] = [];
      map[key]!.push(item);
    }
    return map;
  }, [calendarRounds, defaultTz]);

  const monthCells = useMemo(() => {
    const y = anchorDate.getFullYear();
    const m = anchorDate.getMonth();
    const first = new Date(y, m, 1).getDay();
    const days = new Date(y, m + 1, 0).getDate();
    const cells: (Date | null)[] = [];
    for (let i = 0; i < first; i++) cells.push(null);
    for (let d = 1; d <= days; d++) cells.push(new Date(y, m, d));
    return cells;
  }, [anchorDate]);

  const weekDays = useMemo(() => {
    const start = new Date(anchorDate);
    start.setDate(start.getDate() - start.getDay());
    return Array.from({ length: 7 }, (_, i) => {
      const d = new Date(start);
      d.setDate(start.getDate() + i);
      return d;
    });
  }, [anchorDate]);

  const todayKey = formatDateKeyInTimezone(new Date(nowMs), defaultTz);
  const tomorrowKey = formatDateKeyInTimezone(new Date(nowMs + 86_400_000), defaultTz);

  const filteredRecruiters = useMemo(() => {
    const q = recQuery.trim().toLowerCase();
    if (!q) return recruiters;
    return recruiters.filter((r) => `${r.name} ${r.company ?? ''} ${r.designation ?? ''}`.toLowerCase().includes(q));
  }, [recruiters, recQuery]);

  const comparedOffers = useMemo(() => offers.filter((o) => compareIds.includes(o.id)).slice(0, 3), [offers, compareIds]);

  return (
    <div className="jp-reveal">
      <div className="jp-hero-row" style={{ marginBottom: 20, gap: 16 }}>
        <div>
          <h2 className="jp-page-title">Interviews & Offers</h2>
          <p className="jp-page-subtitle">
            Time-aware schedule, conflict detection, technical assessments, recruiters, and offer comparisons.
          </p>
        </div>
        <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap' }}>
          <Button variant="primary" size="sm" onClick={() => openCreateSchedule('TECHNICAL_INTERVIEW')} disabled={!hasApplications}>
            Schedule interview
          </Button>
          <Button variant="secondary" size="sm" onClick={openRecruiterModal} disabled={!hasApplications}>
            Add recruiter
          </Button>
          <Button variant="secondary" size="sm" onClick={openOfferModal} disabled={!hasApplications}>
            Record offer
          </Button>
        </div>
      </div>

      {/* KPI Strip */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12, marginBottom: 20 }}>
        {[
          { label: 'Upcoming interviews', value: upcomingInterviews.length },
          { label: 'Past · awaiting update', value: pastAwaitingInterviews.length },
          { label: 'Pending assessments', value: pendingAssessmentsCount },
          { label: 'Completed rounds', value: completedCount },
          { label: 'Pending offers', value: pendingOffersCount },
        ].map((kpi) => (
          <div key={kpi.label} className="jp-card" style={{ padding: '14px 16px' }}>
            <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>{kpi.label}</p>
            <p className="jp-tabular" style={{ marginTop: 4, fontSize: '1.5rem', fontWeight: 600 }}>{kpi.value}</p>
          </div>
        ))}
      </div>

      {/* Section Tabs */}
      <div style={{ marginBottom: 20, overflowX: 'auto' }}>
        <SegmentedControl
          label="Interviews section"
          value={tab}
          onChange={setTab}
          options={[
            { value: 'overview', label: 'Overview' },
            { value: 'calendar', label: 'Calendar' },
            { value: 'assessments', label: 'Assessments' },
            { value: 'recruiters', label: 'Recruiters' },
            { value: 'offers', label: 'Offers' },
          ]}
        />
      </div>

      {error ? (
        <ErrorState title="Could not load interview hub" description={error} onRetry={loadAll} />
      ) : loading ? (
        <div className="jp-stack" style={{ gap: 12 }}>
          <Skeleton width="100%" height={110} />
          <Skeleton width="100%" height={80} />
        </div>
      ) : !hasApplications ? (
        <EmptyState
          title="No applications available yet"
          description="Track an application first so you can schedule interviews, add recruiters, and record offers."
          actionLabel="Open Applications"
          onAction={onNavigateApplications}
        />
      ) : tab === 'overview' ? (
        <div className="jp-stack" style={{ gap: 18 }}>
          {nextSpotlight ? (
            <TiltCard className="jp-card jp-card--elevated">
              <div style={{ padding: 24 }}>
                <div className="jp-row-between" style={{ alignItems: 'flex-start', gap: 12, flexWrap: 'wrap' }}>
                  <div>
                    <Badge tone={timingTone(nextSpotlight.info.timing)}>{nextSpotlight.info.label}</Badge>
                    <h3 style={{ marginTop: 10, fontSize: '1.35rem', fontWeight: 600 }}>{nextSpotlight.round.title}</h3>
                    <p style={{ marginTop: 3, color: 'var(--text-secondary)', fontSize: 'var(--text-support)' }}>
                      {nextSpotlight.round.companyName || 'Employer'} · {nextSpotlight.round.jobTitle || 'Role'} · Round {nextSpotlight.round.roundNumber}
                    </p>
                  </div>
                  <Badge tone="neutral">{nextSpotlight.round.status}</Badge>
                </div>

                <div className="jp-row" style={{ marginTop: 14, gap: 10, flexWrap: 'wrap', fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  <span>{formatDateTime(nextSpotlight.round.scheduledAt, nextSpotlight.round.timezone)}</span>
                  <span>· {nextSpotlight.round.timezone}</span>
                  <span>· {nextSpotlight.round.mode}</span>
                  {nextSpotlight.round.durationMinutes ? <span>· {nextSpotlight.round.durationMinutes} min</span> : null}
                </div>

                <div className="jp-row" style={{ marginTop: 18, gap: 8, flexWrap: 'wrap' }}>
                  {isSafeUrl(nextSpotlight.round.meetingUrl) ? (
                    <a href={nextSpotlight.round.meetingUrl!} target="_blank" rel="noopener noreferrer" className="jp-btn jp-btn--primary jp-btn--sm">
                      Join interview <ArrowUpRightIcon size={13} />
                    </a>
                  ) : null}
                  <Button variant="secondary" size="sm" onClick={() => openEditOrReschedule(nextSpotlight.round, true)}>
                    Reschedule
                  </Button>
                  <Button variant="secondary" size="sm" onClick={() => openCompleteModal(nextSpotlight.round)}>
                    Record completion
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => setCancelTarget(nextSpotlight.round)}>
                    Cancel
                  </Button>
                </div>
              </div>
            </TiltCard>
          ) : (
            <EmptyState
              title="No upcoming interviews scheduled"
              description="Schedule your next screening, technical, or HR round to stay prepared."
              actionLabel="Schedule interview"
              onAction={() => openCreateSchedule('TECHNICAL_INTERVIEW')}
            />
          )}

          {pastAwaitingInterviews.length > 0 ? (
            <section className="jp-stack" style={{ gap: 10 }}>
              <h3 style={{ fontSize: '0.95rem', fontWeight: 600, color: 'var(--accent-warning)' }}>
                Past interviews awaiting update ({pastAwaitingInterviews.length})
              </h3>
              {pastAwaitingInterviews.map(({ round, info }) => (
                <div key={round.id} className="jp-card jp-row-between" style={{ padding: '16px 20px', gap: 12, flexWrap: 'wrap' }}>
                  <div>
                    <p style={{ fontWeight: 600 }}>{round.title}</p>
                    <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                      {round.companyName} · {formatDateTime(round.scheduledAt, round.timezone)}
                    </p>
                  </div>
                  <div className="jp-row" style={{ gap: 8 }}>
                    <Badge tone={timingTone(info.timing)}>{info.label}</Badge>
                    <Button variant="secondary" size="sm" onClick={() => openEditOrReschedule(round, true)}>Reschedule</Button>
                    <Button variant="primary" size="sm" onClick={() => openCompleteModal(round)}>Record completion</Button>
                  </div>
                </div>
              ))}
            </section>
          ) : null}

          {upcomingInterviews.length > 1 ? (
            <section className="jp-stack" style={{ gap: 10 }}>
              <h3 style={{ fontSize: '0.95rem', fontWeight: 600 }}>Upcoming schedule</h3>
              {upcomingInterviews.slice(1).map(({ round, info }) => (
                <div key={round.id} className="jp-card jp-row-between" style={{ padding: '16px 20px', gap: 12, flexWrap: 'wrap' }}>
                  <div>
                    <p style={{ fontWeight: 600 }}>{round.title}</p>
                    <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                      {round.companyName} · {formatDateTime(round.scheduledAt, round.timezone)}
                    </p>
                  </div>
                  <div className="jp-row" style={{ gap: 8 }}>
                    <Badge tone={timingTone(info.timing)}>{info.label}</Badge>
                    <Button variant="secondary" size="sm" onClick={() => openEditOrReschedule(round, true)}>Reschedule</Button>
                    <Button variant="ghost" size="sm" onClick={() => openCompleteModal(round)}>Complete</Button>
                  </div>
                </div>
              ))}
            </section>
          ) : null}
        </div>
      ) : tab === 'calendar' ? (
        <div className="jp-stack" style={{ gap: 16 }}>
          <div className="jp-card" style={{ padding: 16 }}>
            <div className="jp-row-between" style={{ flexWrap: 'wrap', gap: 10 }}>
              <SegmentedControl
                label="Calendar view mode"
                value={calMode}
                onChange={setCalMode}
                options={[
                  { value: 'month', label: 'Month' },
                  { value: 'week', label: 'Week' },
                  { value: 'agenda', label: 'Agenda' },
                ]}
              />
              <select
                className="jp-select"
                style={{ width: 170 }}
                aria-label="Filter calendar event type"
                value={calTypeFilter}
                onChange={(e) => setCalTypeFilter(e.target.value as CalendarFilterType)}
              >
                <option value="all">All events</option>
                <option value="interviews">Interviews only</option>
                <option value="assessments">Assessments only</option>
              </select>
              <div className="jp-row" style={{ gap: 6 }}>
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => {
                    const next = new Date(anchorDate);
                    if (calMode === 'week') next.setDate(next.getDate() - 7);
                    else next.setMonth(next.getMonth() - 1);
                    setAnchorDate(next);
                  }}
                >
                  Prev
                </Button>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => {
                    const now = new Date();
                    setAnchorDate(now);
                    setSelectedDay(formatDateKeyInTimezone(now, defaultTz));
                  }}
                >
                  Today
                </Button>
                <Button
                  variant="secondary"
                  size="sm"
                  onClick={() => {
                    const next = new Date(anchorDate);
                    if (calMode === 'week') next.setDate(next.getDate() + 7);
                    else next.setMonth(next.getMonth() + 1);
                    setAnchorDate(next);
                  }}
                >
                  Next
                </Button>
              </div>
            </div>
          </div>

          {calMode === 'month' ? (
            <>
              <div className="jp-card" style={{ padding: 20 }}>
                <h3 style={{ fontSize: '1.05rem', fontWeight: 600, marginBottom: 14 }}>
                  {anchorDate.toLocaleString(undefined, { month: 'long', year: 'numeric' })}
                </h3>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, minmax(0, 1fr))', gap: 6, marginBottom: 6 }}>
                  {['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].map((d) => (
                    <div key={d} style={{ textAlign: 'center', fontSize: '0.72rem', color: 'var(--text-muted)' }}>{d}</div>
                  ))}
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, minmax(0, 1fr))', gap: 6 }}>
                  {monthCells.map((dateObj, idx) => {
                    if (!dateObj) return <div key={`empty-${idx}`} />;
                    const key = formatDateKeyInTimezone(dateObj, defaultTz);
                    const dayItems = eventsByDay[key] ?? [];
                    const isToday = key === todayKey;
                    const isSelected = key === selectedDay;
                    return (
                      <button
                        key={key}
                        type="button"
                        onClick={() => setSelectedDay(key)}
                        style={{
                          minHeight: 58,
                          padding: 6,
                          borderRadius: 'var(--radius-sm)',
                          border: `1px solid ${isSelected ? 'var(--accent-primary)' : isToday ? 'rgba(10,132,255,0.45)' : 'var(--border-subtle)'}`,
                          background: isSelected ? 'rgba(10,132,255,0.14)' : 'var(--bg-secondary)',
                          color: 'var(--text-primary)',
                          textAlign: 'left',
                          cursor: 'pointer',
                          display: 'flex',
                          flexDirection: 'column',
                          justifyContent: 'space-between',
                        }}
                      >
                        <span className="jp-tabular" style={{ fontSize: '0.8rem', fontWeight: isToday ? 700 : 500 }}>
                          {dateObj.getDate()}
                        </span>
                        {dayItems.length > 0 ? (
                          <span style={{ fontSize: '0.68rem', color: 'var(--accent-primary)' }}>
                            {dayItems.length} event{dayItems.length === 1 ? '' : 's'}
                          </span>
                        ) : null}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="jp-card" style={{ padding: 20 }}>
                <h4 style={{ fontSize: '0.95rem', fontWeight: 600, marginBottom: 10 }}>Agenda for {selectedDay}</h4>
                {(eventsByDay[selectedDay] ?? []).length === 0 ? (
                  <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-muted)' }}>No activities scheduled on this date.</p>
                ) : (
                  <div className="jp-stack" style={{ gap: 10 }}>
                    {(eventsByDay[selectedDay] ?? []).map(({ round, info }) => (
                      <div key={round.id} className="jp-row-between" style={{ padding: '12px 14px', borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)', gap: 10, flexWrap: 'wrap' }}>
                        <div>
                          <p style={{ fontWeight: 600 }}>{round.title}</p>
                          <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                            {round.companyName} · {formatDateTime(round.scheduledAt, round.timezone)} · {round.mode}
                          </p>
                        </div>
                        <div className="jp-row" style={{ gap: 6 }}>
                          <Badge tone={timingTone(info.timing)}>{info.label}</Badge>
                          {ACTIVE_ROUND_STATUSES.has(round.status) ? (
                            <Button variant="ghost" size="sm" onClick={() => openEditOrReschedule(round, true)}>Reschedule</Button>
                          ) : null}
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </>
          ) : calMode === 'week' ? (
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 10 }}>
              {weekDays.map((d) => {
                const key = formatDateKeyInTimezone(d, defaultTz);
                const dayItems = eventsByDay[key] ?? [];
                const isToday = key === todayKey;
                return (
                  <div
                    key={key}
                    className="jp-card"
                    style={{ padding: 14, borderColor: isToday ? 'var(--accent-primary)' : undefined }}
                  >
                    <p style={{ fontSize: '0.78rem', fontWeight: 600, color: isToday ? 'var(--accent-primary)' : 'var(--text-secondary)', marginBottom: 8 }}>
                      {d.toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
                    </p>
                    {dayItems.length === 0 ? (
                      <p style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>Free</p>
                    ) : (
                      <div className="jp-stack" style={{ gap: 8 }}>
                        {dayItems.map(({ round, info }) => (
                          <div key={round.id} style={{ padding: 8, borderRadius: 'var(--radius-sm)', background: 'var(--bg-secondary)', fontSize: '0.76rem' }}>
                            <p style={{ fontWeight: 600, color: 'var(--text-primary)' }}>{round.title}</p>
                            <p style={{ color: 'var(--text-muted)' }}>{round.companyName}</p>
                            <div style={{ marginTop: 4 }}>
                              <Badge tone={timingTone(info.timing)}>{info.label}</Badge>
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="jp-stack" style={{ gap: 16 }}>
              {[
                { label: 'Today', list: eventsByDay[todayKey] ?? [] },
                { label: 'Tomorrow', list: eventsByDay[tomorrowKey] ?? [] },
                {
                  label: 'Upcoming',
                  list: calendarRounds.filter(({ info }) => {
                    if (!info.startMs || !info.isUpcomingOrActive) return false;
                    const k = formatDateKeyInTimezone(new Date(info.startMs), defaultTz);
                    return k !== todayKey && k !== tomorrowKey;
                  }),
                },
                { label: 'Past · awaiting update', list: calendarRounds.filter(({ info }) => info.timing === 'PAST_AWAITING_UPDATE') },
              ].map((sec) => (
                <section key={sec.label} className="jp-card" style={{ padding: 18 }}>
                  <div className="jp-row-between" style={{ marginBottom: 10 }}>
                    <h4 style={{ fontSize: '0.95rem', fontWeight: 600 }}>{sec.label}</h4>
                    <Badge tone="neutral">{sec.list.length}</Badge>
                  </div>
                  {sec.list.length === 0 ? (
                    <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>No activities.</p>
                  ) : (
                    <div className="jp-stack" style={{ gap: 8 }}>
                      {sec.list.map(({ round, info }) => (
                        <div key={round.id} className="jp-row-between" style={{ padding: '10px 12px', borderRadius: 'var(--radius-sm)', background: 'var(--bg-secondary)', gap: 8, flexWrap: 'wrap' }}>
                          <div>
                            <p style={{ fontWeight: 600 }}>{round.title}</p>
                            <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                              {round.companyName} · {formatDateTime(round.scheduledAt, round.timezone)}
                            </p>
                          </div>
                          <Badge tone={timingTone(info.timing)}>{info.label}</Badge>
                        </div>
                      ))}
                    </div>
                  )}
                </section>
              ))}
            </div>
          )}
        </div>
      ) : tab === 'assessments' ? (
        assessments.length === 0 ? (
          <EmptyState
            title="No assessments recorded"
            description="Schedule an online assessment or coding test to track deadlines and completion status."
            actionLabel="Add assessment"
            onAction={() => openCreateSchedule('ONLINE_ASSESSMENT')}
          />
        ) : (
          <div className="jp-stack" style={{ gap: 12 }}>
            {assessments.map(({ round, info }) => (
              <div key={round.id} className="jp-card jp-row-between" style={{ padding: '18px 20px', gap: 12, flexWrap: 'wrap' }}>
                <div>
                  <h3 style={{ fontWeight: 600 }}>{round.title}</h3>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)', marginTop: 2 }}>
                    {round.companyName} · {round.jobTitle} · Due {formatDateTime(round.scheduledAt, round.timezone)}
                  </p>
                </div>
                <div className="jp-row" style={{ gap: 8, flexWrap: 'wrap' }}>
                  <Badge tone={timingTone(info.timing)}>{info.label}</Badge>
                  {isSafeUrl(round.meetingUrl) ? (
                    <a href={round.meetingUrl!} target="_blank" rel="noopener noreferrer" className="jp-btn jp-btn--ghost jp-btn--sm">
                      Open link <ArrowUpRightIcon size={13} />
                    </a>
                  ) : null}
                  {ACTIVE_ROUND_STATUSES.has(round.status) ? (
                    <>
                      <Button variant="secondary" size="sm" onClick={() => openEditOrReschedule(round, true)}>Reschedule</Button>
                      <Button variant="primary" size="sm" onClick={() => openCompleteModal(round)}>Record completion</Button>
                    </>
                  ) : null}
                </div>
              </div>
            ))}
          </div>
        )
      ) : tab === 'recruiters' ? (
        <div className="jp-stack" style={{ gap: 16 }}>
          <div className="jp-card" style={{ padding: 14 }}>
            <div className="jp-input-wrap">
              <span className="jp-input-icon"><SearchIcon size={15} /></span>
              <input
                className="jp-input jp-input--with-icon"
                placeholder="Search recruiters by name or company"
                value={recQuery}
                onChange={(e) => setRecQuery(e.target.value)}
              />
            </div>
          </div>

          {filteredRecruiters.length === 0 ? (
            <EmptyState
              title="No recruiter contacts yet"
              description="Save recruiter emails, phone numbers, and LinkedIn profiles linked to your applications."
              actionLabel="Add recruiter"
              onAction={openRecruiterModal}
            />
          ) : (
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(280px, 1fr))', gap: 14 }}>
              {filteredRecruiters.map((r) => (
                <div key={r.id} className="jp-card" style={{ padding: 18 }}>
                  <h3 style={{ fontWeight: 600 }}>{r.name}</h3>
                  <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)', marginTop: 2 }}>
                    {[r.designation, r.company].filter(Boolean).join(' · ') || 'Recruiter'}
                  </p>
                  <div className="jp-stack" style={{ gap: 4, marginTop: 12, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                    {r.email ? <p>Email: {r.email}</p> : null}
                    {r.phoneNumber ? <p>Phone: {r.phoneNumber}</p> : null}
                    {r.notes ? <p style={{ marginTop: 4, color: 'var(--text-secondary)' }}>{r.notes}</p> : null}
                  </div>
                  {isSafeUrl(r.profileUrl) ? (
                    <a href={r.profileUrl!} target="_blank" rel="noopener noreferrer" className="jp-btn jp-btn--ghost jp-btn--sm" style={{ marginTop: 10 }}>
                      View profile <ArrowUpRightIcon size={13} />
                    </a>
                  ) : null}
                </div>
              ))}
            </div>
          )}
        </div>
      ) : (
        <div className="jp-stack" style={{ gap: 18 }}>
          {offers.length === 0 ? (
            <EmptyState
              title="No employment offers recorded yet"
              description="Record full-time or internship offers to track deadlines, compensation, and compare side by side."
              actionLabel="Record offer"
              onAction={openOfferModal}
            />
          ) : (
            <>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(300px, 1fr))', gap: 14 }}>
                {offers.map((o) => {
                  const app = appSummaryMap[o.applicationId];
                  const selected = compareIds.includes(o.id);
                  const isPending = !o.decision || o.decision === 'PENDING';
                  return (
                    <div key={o.id} className="jp-card" style={{ padding: 20, borderColor: selected ? 'var(--accent-primary)' : undefined }}>
                      <div className="jp-row-between" style={{ alignItems: 'flex-start' }}>
                        <div>
                          <h3 style={{ fontWeight: 600 }}>{o.offeredDesignation || app?.snapshotJobTitle || 'Offer'}</h3>
                          <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                            {app?.snapshotCompanyName || 'Employer'} · {o.employmentType || 'FULL_TIME'}
                          </p>
                        </div>
                        <Badge tone={offerStatusTone(o.decision)}>{o.decision || 'PENDING'}</Badge>
                      </div>
                      <div className="jp-stack" style={{ gap: 4, marginTop: 14, fontSize: 'var(--text-support)' }}>
                        {o.internshipStipend != null ? (
                          <p className="jp-tabular" style={{ fontWeight: 600 }}>{formatMoney(o.internshipStipend, o.currency, '/ month')}</p>
                        ) : (
                          <p className="jp-tabular" style={{ fontWeight: 600 }}>{formatMoney(o.annualCompensation, o.currency, '/ year')}</p>
                        )}
                        {o.workLocation ? <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>{o.workLocation}</p> : null}
                        {o.responseDeadline ? <p style={{ fontSize: 'var(--text-label)', color: 'var(--accent-warning)' }}>Deadline: {o.responseDeadline}</p> : null}
                      </div>
                      <div className="jp-row" style={{ marginTop: 16, gap: 6, flexWrap: 'wrap' }}>
                        <Button variant={selected ? 'accent' : 'secondary'} size="sm" onClick={() => toggleCompare(o.id)}>
                          {selected ? 'Selected' : 'Compare'}
                        </Button>
                        {isPending ? (
                          <>
                            <Button variant="primary" size="sm" onClick={() => setOfferDecisionTarget({ offer: o, decision: 'ACCEPTED' })}>
                              Accept
                            </Button>
                            <Button variant="ghost" size="sm" onClick={() => setOfferDecisionTarget({ offer: o, decision: 'DECLINED' })}>
                              Decline
                            </Button>
                          </>
                        ) : null}
                      </div>
                    </div>
                  );
                })}
              </div>

              {comparedOffers.length >= 2 ? (
                <div className="jp-card" style={{ padding: 20, overflowX: 'auto' }}>
                  <h3 style={{ fontSize: '1.05rem', fontWeight: 600, marginBottom: 12 }}>Side-by-side comparison</h3>
                  {new Set(comparedOffers.map((o) => o.currency || 'INR')).size > 1 ? (
                    <p style={{ fontSize: 'var(--text-label)', color: 'var(--accent-warning)', marginBottom: 12 }}>
                      Selected offers use different currencies. Values are displayed natively without automatic conversion.
                    </p>
                  ) : null}
                  <table className="jp-table" style={{ width: '100%', borderCollapse: 'collapse' }}>
                    <thead>
                      <tr style={{ borderBottom: '1px solid var(--border-subtle)', textAlign: 'left', fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                        <th style={{ padding: '10px 12px' }}>Attribute</th>
                        {comparedOffers.map((o) => (
                          <th key={o.id} style={{ padding: '10px 12px', color: 'var(--text-primary)' }}>
                            {appSummaryMap[o.applicationId]?.snapshotCompanyName || o.offeredDesignation || 'Offer'}
                          </th>
                        ))}
                      </tr>
                    </thead>
                    <tbody style={{ fontSize: 'var(--text-support)' }}>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Role</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }}>{o.offeredDesignation || 'Not specified'}</td>)}</tr>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Annual compensation</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }} className="jp-tabular">{formatMoney(o.annualCompensation, o.currency, '/ year')}</td>)}</tr>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Fixed salary</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }} className="jp-tabular">{formatMoney(o.fixedCompensation, o.currency)}</td>)}</tr>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Variable</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }} className="jp-tabular">{formatMoney(o.variableComp, o.currency)}</td>)}</tr>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Internship stipend</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }} className="jp-tabular">{formatMoney(o.internshipStipend, o.currency, '/ month')}</td>)}</tr>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Location</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }}>{o.workLocation || 'Not specified'}</td>)}</tr>
                      <tr><td style={{ padding: '10px 12px', color: 'var(--text-muted)' }}>Decision deadline</td>{comparedOffers.map((o) => <td key={o.id} style={{ padding: '10px 12px' }}>{o.responseDeadline || 'Not specified'}</td>)}</tr>
                    </tbody>
                  </table>
                </div>
              ) : null}
            </>
          )}
        </div>
      )}

      {/* Schedule / Edit / Reschedule Modal */}
      <Modal
        open={schedModalOpen}
        onClose={() => { setSchedModalOpen(false); setEditingRound(null); }}
        title={editingRound ? (isRescheduleMode ? 'Reschedule interview' : 'Edit interview') : 'Schedule interview or assessment'}
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => { setSchedModalOpen(false); setEditingRound(null); }}>Cancel</Button>
            <Button variant="primary" loading={schedBusy} onClick={handleSaveSchedule}>
              {editingRound ? (isRescheduleMode ? 'Confirm reschedule' : 'Save changes') : 'Save round'}
            </Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 12 }}>
          <ApplicationPicker
            id="sc-app"
            value={schedAppId}
            selectedLabel={schedAppLabel}
            disabled={Boolean(editingRound)}
            onChange={(id, app) => {
              setSchedAppId(id);
              setSchedAppLabel(`${app.snapshotCompanyName || 'Employer'} — ${app.snapshotJobTitle || 'Role'}`);
            }}
          />

          {isRescheduleMode && editingRound?.scheduledAt ? (
            <div style={{ padding: '10px 12px', borderRadius: 'var(--radius-sm)', background: 'var(--bg-secondary)', fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
              Previous schedule: <strong style={{ color: 'var(--text-primary)' }}>{formatDateTime(editingRound.scheduledAt, editingRound.timezone)}</strong>
            </div>
          ) : null}

          <div className="jp-form-grid-2" style={{ gap: 10 }}>
            <div className="jp-field">
              <label htmlFor="sc-type" className="jp-field__label">Type</label>
              <select id="sc-type" className="jp-select" value={schedType} disabled={Boolean(editingRound)} onChange={(e) => setSchedType(e.target.value)}>
                {ROUND_TYPES.map((rt) => <option key={rt.value} value={rt.value}>{rt.label}</option>)}
              </select>
            </div>
            <div className="jp-field">
              <label htmlFor="sc-num" className="jp-field__label">Round #</label>
              <input id="sc-num" type="number" min={1} className="jp-input" value={schedRoundNum} disabled={Boolean(editingRound)} onChange={(e) => setSchedRoundNum(Number(e.target.value))} />
            </div>
          </div>

          <div className="jp-field">
            <label htmlFor="sc-title" className="jp-field__label">Title</label>
            <input id="sc-title" className="jp-input" placeholder="e.g. Technical Deep Dive — Spring Boot" value={schedTitle} onChange={(e) => setSchedTitle(e.target.value)} />
          </div>

          <div className="jp-form-grid-2" style={{ gap: 10 }}>
            <div className="jp-field">
              <label htmlFor="sc-dt" className="jp-field__label">Date & time</label>
              <input
                id="sc-dt"
                type="datetime-local"
                className="jp-input"
                value={schedDateTime}
                onChange={(e) => {
                  setSchedDateTime(e.target.value);
                  setSelectedAmbiguousUtc('');
                  setAllowOverlapConfirmed(false);
                }}
              />
            </div>
            <div className="jp-field">
              <label htmlFor="sc-tz" className="jp-field__label">Timezone</label>
              <select
                id="sc-tz"
                className="jp-select"
                value={schedTimezone}
                onChange={(e) => {
                  setSchedTimezone(e.target.value);
                  setSelectedAmbiguousUtc('');
                  setAllowOverlapConfirmed(false);
                }}
              >
                {Array.from(new Set([defaultTz, ...TIMEZONES])).map((tz) => (
                  <option key={tz} value={tz}>{tz}</option>
                ))}
              </select>
            </div>
          </div>

          {scheduleTimeResolution?.status === 'AMBIGUOUS' ? (
            <div style={{ padding: '12px 14px', borderRadius: 'var(--radius-md)', background: 'rgba(255,159,10,0.08)', border: '1px solid rgba(255,159,10,0.4)', fontSize: 'var(--text-label)' }}>
              <p style={{ fontWeight: 600, color: 'var(--accent-warning)', marginBottom: 6 }}>
                Ambiguous local time (daylight-saving overlap)
              </p>
              <p style={{ color: 'var(--text-secondary)', marginBottom: 8 }}>
                This time occurs twice in {schedTimezone}. Select which occurrence to schedule:
              </p>
              <div className="jp-stack" style={{ gap: 6 }}>
                {scheduleTimeResolution.candidates.map((c) => (
                  <label key={c.utcIso} className="jp-check">
                    <input
                      type="radio"
                      name="ambiguous-utc"
                      checked={selectedAmbiguousUtc === c.utcIso}
                      onChange={() => {
                        setSelectedAmbiguousUtc(c.utcIso);
                        setAllowOverlapConfirmed(false);
                      }}
                    />
                    <span>{c.offsetLabel} — {c.utcIso}</span>
                  </label>
                ))}
              </div>
            </div>
          ) : scheduleTimeResolution?.status === 'NONEXISTENT' ? (
            <p style={{ fontSize: 'var(--text-label)', color: 'var(--accent-negative)' }}>
              This local time does not exist in {schedTimezone} due to daylight-saving spring-forward. Choose a different time.
            </p>
          ) : scheduleTimeResolution?.status === 'INVALID_TIMEZONE' ? (
            <p style={{ fontSize: 'var(--text-label)', color: 'var(--accent-negative)' }}>
              Invalid IANA timezone selected.
            </p>
          ) : null}

          <div className="jp-form-grid-2" style={{ gap: 10 }}>
            <div className="jp-field">
              <label htmlFor="sc-dur" className="jp-field__label">Duration (min)</label>
              <input id="sc-dur" type="number" min={15} className="jp-input" value={schedDuration} onChange={(e) => { setSchedDuration(Number(e.target.value)); setAllowOverlapConfirmed(false); }} />
            </div>
            <div className="jp-field">
              <label htmlFor="sc-mode" className="jp-field__label">Mode</label>
              <select id="sc-mode" className="jp-select" value={schedMode} onChange={(e) => setSchedMode(e.target.value)}>
                <option value="ONLINE">Online / Video</option>
                <option value="TELEPHONE">Telephone</option>
                <option value="OFFLINE">In-person / Offline</option>
              </select>
            </div>
          </div>

          {proposedConflicts.length > 0 ? (
            <div style={{ padding: '12px 14px', borderRadius: 'var(--radius-md)', background: 'rgba(255,159,10,0.08)', border: '1px solid rgba(255,159,10,0.4)', fontSize: 'var(--text-label)' }}>
              <p style={{ fontWeight: 600, color: 'var(--accent-warning)', marginBottom: 4 }}>Scheduling conflict detected</p>
              {proposedConflicts.map((c) => (
                <p key={c.round.id} style={{ color: 'var(--text-secondary)' }}>
                  Overlaps <strong>{c.round.title}</strong> ({formatTimeRange(c.existingStartMs, c.existingEndMs, schedTimezone)}).
                </p>
              ))}
              <label className="jp-check" style={{ marginTop: 8 }}>
                <input type="checkbox" checked={allowOverlapConfirmed} onChange={(e) => setAllowOverlapConfirmed(e.target.checked)} />
                <span>I understand and want to schedule this overlapping event intentionally.</span>
              </label>
            </div>
          ) : null}

          {schedMode === 'OFFLINE' ? (
            <div className="jp-field">
              <label htmlFor="sc-loc" className="jp-field__label">Location / Venue</label>
              <input id="sc-loc" className="jp-input" value={schedLocation} onChange={(e) => setSchedLocation(e.target.value)} />
            </div>
          ) : (
            <div className="jp-field">
              <label htmlFor="sc-url" className="jp-field__label">Meeting / Assessment URL</label>
              <input id="sc-url" className="jp-input" placeholder="https://..." value={schedUrl} onChange={(e) => setSchedUrl(e.target.value)} />
            </div>
          )}

          <div className="jp-field">
            <label htmlFor="sc-iv" className="jp-field__label">Interviewer (optional)</label>
            <input id="sc-iv" className="jp-input" value={schedInterviewer} onChange={(e) => setSchedInterviewer(e.target.value)} />
          </div>
          <div className="jp-field">
            <label htmlFor="sc-notes" className="jp-field__label">Preparation notes</label>
            <textarea id="sc-notes" className="jp-input" rows={3} value={schedNotes} onChange={(e) => setSchedNotes(e.target.value)} />
          </div>
        </div>
      </Modal>

      {/* Cancel Interview Confirmation */}
      <Modal
        open={Boolean(cancelTarget)}
        onClose={() => setCancelTarget(null)}
        title="Cancel interview round?"
        description="Cancelled rounds are removed from upcoming metrics and preserved in your history."
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setCancelTarget(null)}>Keep scheduled</Button>
            <Button variant="primary" loading={cancelBusy} onClick={handleConfirmCancel}>Confirm cancel</Button>
          </div>
        }
      >
        <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
          {cancelTarget ? `${cancelTarget.title} — ${cancelTarget.companyName || 'Employer'}` : ''}
        </p>
      </Modal>

      {/* Complete Interview / Assessment Modal */}
      <Modal
        open={Boolean(completeTarget)}
        onClose={closeCompleteModal}
        title="Record round completion"
        description={completeTarget ? `${completeTarget.title} · ${completeTarget.companyName || ''}` : undefined}
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={closeCompleteModal}>Cancel</Button>
            <Button variant="primary" loading={completeBusy} onClick={handleCompleteSubmit}>Mark completed</Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 12 }}>
          <div className="jp-field">
            <label htmlFor="cp-res" className="jp-field__label">Outcome / Result</label>
            <select id="cp-res" className="jp-select" value={resultDraft} onChange={(e) => setResultDraft(e.target.value)}>
              <option value="PENDING">Awaiting result</option>
              <option value="PASSED">Passed / Advanced</option>
              <option value="FAILED">Not selected</option>
            </select>
          </div>
          <div className="jp-field">
            <label htmlFor="cp-fb" className="jp-field__label">Feedback & questions encountered</label>
            <textarea id="cp-fb" className="jp-input" rows={4} value={feedbackDraft} onChange={(e) => setFeedbackDraft(e.target.value)} />
          </div>
        </div>
      </Modal>

      {/* Add Recruiter Modal */}
      <Modal
        open={recModalOpen}
        onClose={() => setRecModalOpen(false)}
        title="Add recruiter contact"
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setRecModalOpen(false)}>Cancel</Button>
            <Button variant="primary" loading={recBusy} onClick={handleRecruiterSubmit}>Save recruiter</Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 10 }}>
          <ApplicationPicker
            id="rc-app"
            label="Linked application"
            value={recAppId}
            selectedLabel={recAppLabel}
            onChange={(id, app) => {
              setRecAppId(id);
              setRecAppLabel(`${app.snapshotCompanyName || 'Employer'} — ${app.snapshotJobTitle || 'Role'}`);
            }}
          />
          <input className="jp-input" placeholder="Full name *" value={recName} onChange={(e) => setRecName(e.target.value)} />
          <div className="jp-form-grid-2" style={{ gap: 8 }}>
            <input className="jp-input" placeholder="Designation" value={recDesignation} onChange={(e) => setRecDesignation(e.target.value)} />
            <input className="jp-input" placeholder="Company" value={recCompany} onChange={(e) => setRecCompany(e.target.value)} />
          </div>
          <div className="jp-form-grid-2" style={{ gap: 8 }}>
            <input className="jp-input" placeholder="Email" value={recEmail} onChange={(e) => setRecEmail(e.target.value)} />
            <input className="jp-input" placeholder="Phone number" value={recPhone} onChange={(e) => setRecPhone(e.target.value)} />
          </div>
          <input className="jp-input" placeholder="LinkedIn / profile URL" value={recProfileUrl} onChange={(e) => setRecProfileUrl(e.target.value)} />
          <textarea className="jp-input" rows={2} placeholder="Notes" value={recNotes} onChange={(e) => setRecNotes(e.target.value)} />
        </div>
      </Modal>

      {/* Record Offer Modal */}
      <Modal
        open={offerModalOpen}
        onClose={() => setOfferModalOpen(false)}
        title="Record employment offer"
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setOfferModalOpen(false)}>Cancel</Button>
            <Button variant="primary" loading={offerBusy} onClick={handleOfferSubmit}>Save offer</Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 10 }}>
          <ApplicationPicker
            id="of-app"
            label="Application"
            value={offerAppId}
            selectedLabel={offerAppLabel}
            onChange={(id, app) => {
              setOfferAppId(id);
              setOfferAppLabel(`${app.snapshotCompanyName || 'Employer'} — ${app.snapshotJobTitle || 'Role'}`);
            }}
          />
          <input className="jp-input" placeholder="Offered designation" value={offerDesignation} onChange={(e) => setOfferDesignation(e.target.value)} />
          <div className="jp-form-grid-2" style={{ gap: 8 }}>
            <select className="jp-select" value={offerEmpType} onChange={(e) => setOfferEmpType(e.target.value)}>
              <option value="FULL_TIME">Full-time</option>
              <option value="INTERNSHIP">Internship</option>
              <option value="CONTRACT">Contract</option>
            </select>
            <select className="jp-select" value={offerCurrency} onChange={(e) => setOfferCurrency(e.target.value)}>
              <option value="INR">INR (₹)</option>
              <option value="USD">USD ($)</option>
              <option value="EUR">EUR (€)</option>
              <option value="GBP">GBP (£)</option>
            </select>
          </div>
          {offerEmpType === 'INTERNSHIP' ? (
            <input type="number" className="jp-input" placeholder="Monthly stipend" value={offerStipend} onChange={(e) => setOfferStipend(e.target.value)} />
          ) : (
            <div className="jp-form-grid-2" style={{ gap: 8 }}>
              <input type="number" className="jp-input" placeholder="Annual compensation" value={offerAnnual} onChange={(e) => setOfferAnnual(e.target.value)} />
              <input type="number" className="jp-input" placeholder="Fixed salary" value={offerFixed} onChange={(e) => setOfferFixed(e.target.value)} />
            </div>
          )}
          <input type="number" className="jp-input" placeholder="Variable / bonus (optional)" value={offerVariable} onChange={(e) => setOfferVariable(e.target.value)} />
          <input className="jp-input" placeholder="Work location" value={offerLocation} onChange={(e) => setOfferLocation(e.target.value)} />
          <div className="jp-form-grid-2" style={{ gap: 8 }}>
            <div className="jp-field">
              <label htmlFor="of-join" className="jp-field__label">Joining date</label>
              <input id="of-join" type="date" className="jp-input" value={offerJoiningDate} onChange={(e) => setOfferJoiningDate(e.target.value)} />
            </div>
            <div className="jp-field">
              <label htmlFor="of-dl" className="jp-field__label">Decision deadline</label>
              <input id="of-dl" type="date" className="jp-input" value={offerDeadline} onChange={(e) => setOfferDeadline(e.target.value)} />
            </div>
          </div>
          <textarea className="jp-input" rows={2} placeholder="Notes / benefits" value={offerNotes} onChange={(e) => setOfferNotes(e.target.value)} />
        </div>
      </Modal>

      {/* Explicit Offer Decision Confirmation Modal */}
      <Modal
        open={Boolean(offerDecisionTarget)}
        onClose={() => setOfferDecisionTarget(null)}
        title={offerDecisionTarget?.decision === 'ACCEPTED' ? 'Confirm offer acceptance' : 'Confirm offer decline'}
        description={
          offerDecisionTarget?.decision === 'ACCEPTED'
            ? 'Have you already accepted this offer with the employer?'
            : 'Have you already declined this offer with the employer?'
        }
        footer={
          <div className="jp-row" style={{ gap: 8 }}>
            <Button variant="secondary" onClick={() => setOfferDecisionTarget(null)}>Cancel</Button>
            <Button variant="primary" loading={offerDecisionBusy} onClick={handleConfirmOfferDecision}>
              {offerDecisionTarget?.decision === 'ACCEPTED' ? 'Record acceptance' : 'Record decline'}
            </Button>
          </div>
        }
      >
        <div className="jp-stack" style={{ gap: 8, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
          <p>
            <strong style={{ color: 'var(--text-primary)' }}>
              {offerDecisionTarget?.offer.offeredDesignation || 'Offer'}
            </strong>
            {offerDecisionTarget?.offer.workLocation ? ` · ${offerDecisionTarget.offer.workLocation}` : ''}
          </p>
          <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
            JobPilot AI will record your decision and update your application history. No message will be sent to the employer.
          </p>
        </div>
      </Modal>
    </div>
  );
}
