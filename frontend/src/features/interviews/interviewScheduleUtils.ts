import type { InterviewRoundItem } from '../../api/models';

export type DerivedRoundTiming =
  | 'UPCOMING'
  | 'STARTING_SOON'
  | 'IN_PROGRESS'
  | 'PAST_AWAITING_UPDATE'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'UNSCHEDULED';

export const ASSESSMENT_ROUND_TYPES = new Set(['ONLINE_ASSESSMENT', 'CODING_ASSESSMENT', 'APTITUDE_ASSESSMENT']);
export const ACTIVE_ROUND_STATUSES = new Set(['SCHEDULED', 'RESCHEDULED']);

export interface RoundTimingInfo {
  timing: DerivedRoundTiming;
  label: string;
  startMs: number | null;
  endMs: number | null;
  isUpcomingOrActive: boolean;
}

/**
 * Deterministic, clock-based timing classification for interview/assessment rounds.
 * Never fabricates an end time when durationMinutes is absent.
 */
export function classifyRoundTiming(
  round: Pick<InterviewRoundItem, 'status' | 'scheduledAt' | 'durationMinutes'>,
  nowMs: number = Date.now()
): RoundTimingInfo {
  const status = (round.status || '').toUpperCase();
  if (status === 'COMPLETED') {
    return { timing: 'COMPLETED', label: 'Completed', startMs: parseMs(round.scheduledAt), endMs: null, isUpcomingOrActive: false };
  }
  if (status === 'CANCELLED') {
    return { timing: 'CANCELLED', label: 'Cancelled', startMs: parseMs(round.scheduledAt), endMs: null, isUpcomingOrActive: false };
  }

  const startMs = parseMs(round.scheduledAt);
  if (startMs == null) {
    return { timing: 'UNSCHEDULED', label: 'Awaiting schedule', startMs: null, endMs: null, isUpcomingOrActive: false };
  }

  const hasDuration = typeof round.durationMinutes === 'number' && round.durationMinutes > 0;
  const endMs = hasDuration ? startMs + round.durationMinutes! * 60_000 : null;

  if (endMs != null && nowMs >= startMs && nowMs < endMs) {
    return { timing: 'IN_PROGRESS', label: 'In progress', startMs, endMs, isUpcomingOrActive: true };
  }

  const diffMs = startMs - nowMs;
  if (diffMs > 0) {
    if (diffMs <= 30 * 60_000) {
      return { timing: 'STARTING_SOON', label: 'Starting soon', startMs, endMs, isUpcomingOrActive: true };
    }
    return { timing: 'UPCOMING', label: 'Upcoming', startMs, endMs, isUpcomingOrActive: true };
  }

  return { timing: 'PAST_AWAITING_UPDATE', label: 'Past · awaiting update', startMs, endMs, isUpcomingOrActive: false };
}

export interface ScheduleConflict {
  round: InterviewRoundItem;
  existingStartMs: number;
  existingEndMs: number;
}

/**
 * Interval-overlap conflict detection:
 * Two intervals overlap iff proposedStart < existingEnd AND proposedEnd > existingStart.
 * Back-to-back events (proposedStart === existingEnd) do NOT conflict.
 * Cancelled rounds and the excluded roundId (during reschedule) are ignored.
 * Rounds without a valid positive duration are not given a fabricated end time.
 */
export function detectScheduleConflicts(
  existingRounds: InterviewRoundItem[],
  proposedStartMs: number,
  proposedDurationMinutes: number,
  excludeRoundId?: string | null
): ScheduleConflict[] {
  if (!Number.isFinite(proposedStartMs) || !Number.isFinite(proposedDurationMinutes) || proposedDurationMinutes <= 0) {
    return [];
  }
  const proposedEndMs = proposedStartMs + proposedDurationMinutes * 60_000;
  const conflicts: ScheduleConflict[] = [];

  for (const round of existingRounds) {
    if (excludeRoundId && round.id === excludeRoundId) continue;
    const status = (round.status || '').toUpperCase();
    if (!ACTIVE_ROUND_STATUSES.has(status)) continue;

    const existingStartMs = parseMs(round.scheduledAt);
    if (existingStartMs == null) continue;
    const dur = typeof round.durationMinutes === 'number' && round.durationMinutes > 0
      ? round.durationMinutes
      : null;
    if (dur == null) continue; // Do not fabricate durations.

    const existingEndMs = existingStartMs + dur * 60_000;
    if (proposedStartMs < existingEndMs && proposedEndMs > existingStartMs) {
      conflicts.push({ round, existingStartMs, existingEndMs });
    }
  }
  return conflicts;
}

/** Format a local calendar date key (YYYY-MM-DD) safely in the given IANA timezone. */
export function formatDateKeyInTimezone(date: Date, timeZone?: string): string {
  try {
    const parts = new Intl.DateTimeFormat('en-CA', {
      timeZone: timeZone || undefined,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).formatToParts(date);
    const y = parts.find((p) => p.type === 'year')?.value ?? '';
    const m = parts.find((p) => p.type === 'month')?.value ?? '';
    const d = parts.find((p) => p.type === 'day')?.value ?? '';
    if (y && m && d) return `${y}-${m}-${d}`;
  } catch {
    // Fallback to local clock components
  }
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** Convert an ISO UTC timestamp into `YYYY-MM-DDTHH:mm` for `<input type="datetime-local">` in a target timezone. */
export function isoToDateTimeLocalInput(iso: string | null | undefined, timeZone?: string): string {
  const ms = parseMs(iso);
  if (ms == null) return '';
  const date = new Date(ms);
  try {
    const parts = new Intl.DateTimeFormat('en-CA', {
      timeZone: timeZone || undefined,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    }).formatToParts(date);
    const get = (t: string) => parts.find((p) => p.type === t)?.value ?? '00';
    const hour = get('hour') === '24' ? '00' : get('hour');
    return `${get('year')}-${get('month')}-${get('day')}T${hour}:${get('minute')}`;
  } catch {
    return `${formatDateKeyInTimezone(date)}T${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`;
  }
}

export type ZonedTimeResolution =
  | { status: 'VALID'; utcIso: string; candidates: { utcIso: string; offsetLabel: string }[] }
  | { status: 'AMBIGUOUS'; utcIso: null; candidates: { utcIso: string; offsetLabel: string }[] }
  | { status: 'NONEXISTENT' | 'INVALID_TIMEZONE' | 'INVALID_INPUT'; utcIso: null; candidates: [] };

/**
 * Resolves a local `YYYY-MM-DDTHH:mm` wall-clock string inside an IANA timezone.
 * Distinguishes VALID, AMBIGUOUS (DST fall-back overlap returning both UTC instants),
 * NONEXISTENT (DST spring-forward gap), INVALID_TIMEZONE, and INVALID_INPUT.
 */
export function resolveZonedDateTimeInput(localInput: string, timeZone: string): ZonedTimeResolution {
  if (!localInput || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(localInput)) {
    return { status: 'INVALID_INPUT', utcIso: null, candidates: [] };
  }
  const [datePart, timePart] = localInput.split('T');
  const [year, month, day] = datePart!.split('-').map(Number);
  const [hour, minute] = timePart!.split(':').map(Number);
  if (!year || !month || !day || hour == null || minute == null) {
    return { status: 'INVALID_INPUT', utcIso: null, candidates: [] };
  }

  let dtf: Intl.DateTimeFormat;
  try {
    dtf = new Intl.DateTimeFormat('en-US', {
      timeZone,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hour12: false,
    });
  } catch {
    return { status: 'INVALID_TIMEZONE', utcIso: null, candidates: [] };
  }

  const getOffsetMs = (utcMs: number): number => {
    const parts = dtf.formatToParts(new Date(utcMs));
    const get = (t: string) => Number(parts.find((p) => p.type === t)?.value ?? 0);
    const tzHour = get('hour') === 24 ? 0 : get('hour');
    const asIfUtc = Date.UTC(get('year'), get('month') - 1, get('day'), tzHour, get('minute'), get('second'));
    return asIfUtc - utcMs;
  };

  const formatOffset = (offsetMs: number): string => {
    const sign = offsetMs >= 0 ? '+' : '-';
    const absMin = Math.round(Math.abs(offsetMs) / 60_000);
    const hh = String(Math.floor(absMin / 60)).padStart(2, '0');
    const mm = String(absMin % 60).padStart(2, '0');
    return `UTC${sign}${hh}:${mm}`;
  };

  const naiveUtc = Date.UTC(year, month - 1, day, hour, minute, 0, 0);
  // Probe -14h, 0h, +14h around naiveUtc to discover every valid UTC offset on DST transitions.
  const probedOffsets = new Set<number>([
    getOffsetMs(naiveUtc - 14 * 3_600_000),
    getOffsetMs(naiveUtc),
    getOffsetMs(naiveUtc + 14 * 3_600_000),
  ]);

  const seen = new Set<string>();
  const matches: { utcIso: string; offsetLabel: string }[] = [];
  for (const off of probedOffsets) {
    const candidateMs = naiveUtc - off;
    const candidateIso = new Date(candidateMs).toISOString();
    if (seen.has(candidateIso)) continue;
    if (isoToDateTimeLocalInput(candidateIso, timeZone) === localInput) {
      seen.add(candidateIso);
      matches.push({ utcIso: candidateIso, offsetLabel: formatOffset(off) });
    }
  }

  matches.sort((a, b) => a.utcIso.localeCompare(b.utcIso));
  if (matches.length === 0) {
    return { status: 'NONEXISTENT', utcIso: null, candidates: [] };
  }
  if (matches.length > 1) {
    return { status: 'AMBIGUOUS', utcIso: null, candidates: matches };
  }
  return { status: 'VALID', utcIso: matches[0]!.utcIso, candidates: matches };
}

/**
 * Convenience wrapper returning the UTC ISO instant only when unambiguously valid.
 * Returns null for ambiguous, nonexistent, or invalid inputs.
 */
export function zonedDateTimeInputToUtcIso(localInput: string, timeZone: string): string | null {
  const res = resolveZonedDateTimeInput(localInput, timeZone);
  return res.status === 'VALID' ? res.utcIso : null;
}

function parseMs(iso?: string | null): number | null {
  if (!iso) return null;
  const ms = new Date(iso).getTime();
  return Number.isNaN(ms) ? null : ms;
}
