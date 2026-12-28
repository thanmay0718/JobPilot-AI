/**
 * Pure, testable utility helpers for Career Analytics.
 * Keeps formatting, zero-denominator guards, comparison labels, skill normalization,
 * sample-size warnings, and stale-request protection deterministic and reusable.
 */

export type AnalyticsRange = '7d' | '30d' | '90d' | '6m' | 'this_year' | 'all_time' | 'custom';
export type AnalyticsTab = 'overview' | 'applications' | 'interviews' | 'resumes' | 'skills' | 'companies' | 'insights';
export type TimelineGranularity = 'DAILY' | 'WEEKLY' | 'MONTHLY';

export const LOW_SAMPLE_THRESHOLD = 5;

export const RANGE_OPTIONS: { id: AnalyticsRange; label: string; shortLabel: string }[] = [
  { id: '7d', label: 'Last 7 days', shortLabel: '7D' },
  { id: '30d', label: 'Last 30 days', shortLabel: '30D' },
  { id: '90d', label: 'Last 90 days', shortLabel: '90D' },
  { id: '6m', label: 'Last 6 months', shortLabel: '6M' },
  { id: 'this_year', label: 'This year', shortLabel: 'YTD' },
  { id: 'all_time', label: 'All time', shortLabel: 'All' },
  { id: 'custom', label: 'Custom range', shortLabel: 'Custom' },
];

export function formatPercent(value: number | null | undefined, denominator?: number | null): string {
  if (denominator !== undefined && denominator !== null && denominator <= 0) {
    return '—';
  }
  if (value === null || value === undefined || !Number.isFinite(value)) {
    return '—';
  }
  return `${value.toFixed(value % 1 === 0 ? 0 : 1)}%`;
}

export function formatScore(value: number | null | undefined, samples?: number | null): string {
  if (samples !== undefined && samples !== null && samples <= 0) {
    return '—';
  }
  if (value === null || value === undefined || !Number.isFinite(value)) {
    return '—';
  }
  return `${value.toFixed(1)}%`;
}

export function formatDelta(
  changeValue: number | null | undefined,
  changeUnit: string,
  comparisonAvailable: boolean,
  comparisonNote?: string | null
): { text: string; tone: 'positive' | 'negative' | 'neutral' } {
  if (!comparisonAvailable || changeValue === null || changeValue === undefined || !Number.isFinite(changeValue)) {
    return {
      text: comparisonNote || 'Insufficient comparison data',
      tone: 'neutral',
    };
  }
  const sign = changeValue > 0 ? '+' : '';
  if (changeUnit === 'PERCENTAGE_POINTS') {
    return {
      text: `${sign}${changeValue.toFixed(1)} pp vs prev`,
      tone: changeValue > 0 ? 'positive' : changeValue < 0 ? 'negative' : 'neutral',
    };
  }
  if (changeUnit === 'SCORE') {
    return {
      text: `${sign}${changeValue.toFixed(1)} pts vs prev`,
      tone: changeValue > 0 ? 'positive' : changeValue < 0 ? 'negative' : 'neutral',
    };
  }
  if (changeUnit === 'PERCENT') {
    return {
      text: `${sign}${changeValue.toFixed(1)}% vs prev`,
      tone: changeValue > 0 ? 'positive' : changeValue < 0 ? 'negative' : 'neutral',
    };
  }
  return {
    text: `${sign}${changeValue}`,
    tone: changeValue > 0 ? 'positive' : changeValue < 0 ? 'negative' : 'neutral',
  };
}

export function buildRateCaption(numerator: number | null | undefined, denominator: number | null | undefined): string {
  if (numerator === null || numerator === undefined || denominator === null || denominator === undefined) {
    return '';
  }
  if (denominator <= 0) {
    return 'Insufficient data (0 submitted)';
  }
  return `${numerator} of ${denominator} submitted`;
}

export function getSampleSizeWarning(submittedCount: number): string | null {
  if (submittedCount <= 0) return null;
  if (submittedCount < LOW_SAMPLE_THRESHOLD) {
    return `Only ${submittedCount} application${submittedCount === 1 ? '' : 's'} used this resume. More application history is needed for a reliable comparison.`;
  }
  return null;
}

export function formatShortDate(isoOrDate: string | null | undefined): string {
  if (!isoOrDate) return '—';
  const d = new Date(isoOrDate.length === 10 ? `${isoOrDate}T00:00:00Z` : isoOrDate);
  if (Number.isNaN(d.getTime())) return isoOrDate;
  return d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
}

export function formatRelativeTimestamp(iso: string | null | undefined): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function normalizeSkillDisplay(raw: string): string {
  const cleaned = raw.trim().replace(/\s+/g, ' ');
  if (!cleaned) return '';
  const lower = cleaned.toLowerCase();
  const map: Record<string, string> = {
    java: 'Java',
    'core java': 'Java',
    javascript: 'JavaScript',
    js: 'JavaScript',
    typescript: 'TypeScript',
    ts: 'TypeScript',
    springboot: 'Spring Boot',
    'spring-boot': 'Spring Boot',
    'spring boot': 'Spring Boot',
    reactjs: 'React',
    'react.js': 'React',
    react: 'React',
    nodejs: 'Node.js',
    'node.js': 'Node.js',
    postgres: 'PostgreSQL',
    postgresql: 'PostgreSQL',
    k8s: 'Kubernetes',
    kubernetes: 'Kubernetes',
  };
  return map[lower] ?? cleaned;
}

export function humanizeLabel(raw: string | null | undefined): string {
  if (!raw) return '—';
  return raw
    .split('_')
    .filter(Boolean)
    .map((p) => p.charAt(0).toUpperCase() + p.slice(1).toLowerCase())
    .join(' ');
}

export function computeCalendarIntensity(count: number, maxCount: number): 0 | 1 | 2 | 3 | 4 {
  if (count <= 0 || maxCount <= 0) return 0;
  const ratio = count / maxCount;
  if (ratio <= 0.25) return 1;
  if (ratio <= 0.5) return 2;
  if (ratio <= 0.75) return 3;
  return 4;
}

/**
 * Simple monotonic request sequence guard preventing stale responses from overwriting
 * newer filter states or a switched user's workspace.
 */
export function createStaleRequestGuard() {
  let seq = 0;
  return {
    next(): number {
      seq += 1;
      return seq;
    },
    isLatest(token: number): boolean {
      return token === seq;
    },
    invalidate(): void {
      seq += 1;
    },
  };
}

export function buildAnalyticsQueryString(
  filters: {
    range: AnalyticsRange;
    from?: string;
    to?: string;
    company?: string;
    role?: string;
    location?: string;
    employmentType?: string;
    workMode?: string;
    resumeId?: string;
  },
  extra?: Record<string, string | number | undefined>
): string {
  const qs = new URLSearchParams();
  qs.set('range', filters.range);
  if (filters.range === 'custom' && filters.from) qs.set('from', filters.from);
  if (filters.range === 'custom' && filters.to) qs.set('to', filters.to);
  if (filters.company) qs.set('company', filters.company);
  if (filters.role) qs.set('role', filters.role);
  if (filters.location) qs.set('location', filters.location);
  if (filters.employmentType) qs.set('employmentType', filters.employmentType);
  if (filters.workMode) qs.set('workMode', filters.workMode);
  if (filters.resumeId) qs.set('resumeId', filters.resumeId);
  if (extra) {
    for (const [k, v] of Object.entries(extra)) {
      if (v !== undefined && v !== '') qs.set(k, String(v));
    }
  }
  return qs.toString();
}
