export type EmailDeliveryMode =
  | 'INSTANT'
  | 'DAILY_DIGEST'
  | 'CUSTOM_SCHEDULE'
  | 'HYBRID'
  | 'EMAIL_DISABLED';

export type DayCode = 'MON' | 'TUE' | 'WED' | 'THU' | 'FRI' | 'SAT' | 'SUN';

export const ALL_DAYS: DayCode[] = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];
export const WEEKDAYS: DayCode[] = ['MON', 'TUE', 'WED', 'THU', 'FRI'];
export const WEEKENDS: DayCode[] = ['SAT', 'SUN'];
export const MWF_DAYS: DayCode[] = ['MON', 'WED', 'FRI'];

export const MAX_DELIVERY_SLOTS = 2;

export function applyDayPreset(preset: 'EVERY_DAY' | 'WEEKDAYS' | 'WEEKENDS' | 'MWF'): DayCode[] {
  switch (preset) {
    case 'WEEKDAYS':
      return [...WEEKDAYS];
    case 'WEEKENDS':
      return [...WEEKENDS];
    case 'MWF':
      return [...MWF_DAYS];
    default:
      return [...ALL_DAYS];
  }
}

export function isTimeInQuietHours(timeHHMM: string, quietStart?: string | null, quietEnd?: string | null): boolean {
  if (!timeHHMM || !quietStart || !quietEnd) return false;
  const t = timeHHMM.slice(0, 5);
  const s = quietStart.slice(0, 5);
  const e = quietEnd.slice(0, 5);
  if (s === e) return false;
  if (s < e) return t >= s && t < e;
  return t >= s || t < e;
}

export function validateScheduleSlots(
  mode: EmailDeliveryMode,
  days: DayCode[],
  times: string[],
  quietStart?: string | null,
  quietEnd?: string | null
): { valid: boolean; errors: string[]; quietHoursConflict: boolean } {
  const errors: string[] = [];
  if (mode === 'EMAIL_DISABLED' || mode === 'INSTANT') {
    return { valid: true, errors, quietHoursConflict: false };
  }

  const normalizedTimes = times.map((t) => t.trim().slice(0, 5)).filter(Boolean);
  if (normalizedTimes.length === 0) {
    errors.push('Select at least one delivery time.');
  }
  if (normalizedTimes.length > MAX_DELIVERY_SLOTS) {
    errors.push(`You can select at most ${MAX_DELIVERY_SLOTS} delivery times per day.`);
  }
  if (new Set(normalizedTimes).size !== normalizedTimes.length) {
    errors.push('Duplicate delivery times are not allowed.');
  }
  for (const t of normalizedTimes) {
    if (!/^\d{2}:\d{2}$/.test(t)) {
      errors.push(`Invalid delivery time: ${t}`);
    }
  }
  if (mode === 'CUSTOM_SCHEDULE' && days.length === 0) {
    errors.push('Select at least one delivery day for a custom schedule.');
  }

  const quietHoursConflict = normalizedTimes.some((t) => isTimeInQuietHours(t, quietStart, quietEnd));
  return { valid: errors.length === 0, errors, quietHoursConflict };
}

export function formatTime12h(timeHHMM: string): string {
  const [hStr, mStr] = timeHHMM.slice(0, 5).split(':');
  const h = Number(hStr);
  const m = Number(mStr);
  if (Number.isNaN(h) || Number.isNaN(m)) return timeHHMM;
  const suffix = h >= 12 ? 'PM' : 'AM';
  const hour12 = h % 12 === 0 ? 12 : h % 12;
  return `${hour12}:${String(m).padStart(2, '0')} ${suffix}`;
}

export function formatScheduleSummary(
  mode: EmailDeliveryMode,
  days: DayCode[],
  times: string[],
  timezone: string
): string {
  if (mode === 'EMAIL_DISABLED') return 'Recommended job emails are paused.';
  if (mode === 'INSTANT') return 'Instant alerts only for exceptional qualified matches.';
  const timeText = times.length > 0 ? times.map(formatTime12h).join(' & ') : 'No time selected';
  const zoneLabel = timezone === 'Asia/Kolkata' ? 'IST' : timezone;
  if (mode === 'DAILY_DIGEST') return `Daily digest at ${timeText} ${zoneLabel}.`;
  if (days.length === 0) return 'No delivery days selected.';
  const dayLabel =
    days.length === 7
      ? 'Every day'
      : days.length === 5 && WEEKDAYS.every((d) => days.includes(d))
        ? 'Weekdays'
        : days.length === 2 && WEEKENDS.every((d) => days.includes(d))
          ? 'Weekends'
          : days.join(', ');
  const prefix = mode === 'HYBRID' ? 'Instant exceptional + ' : '';
  return `${prefix}${dayLabel} at ${timeText} ${zoneLabel}.`;
}
