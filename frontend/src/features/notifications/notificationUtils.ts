import type { NotificationItem } from '../../api/models.ts';

export type NotificationTimeBucket =
  | 'Today'
  | 'Yesterday'
  | 'Earlier This Week'
  | 'Older Updates';

export type NotificationPriorityBand =
  | 'EXCEPTIONAL'
  | 'STRONG'
  | 'GOOD'
  | 'STANDARD';

export interface NotificationGroup {
  bucket: NotificationTimeBucket;
  items: NotificationItem[];
  unreadCount: number;
}

export function isSafeHttpUrl(url?: string | null): boolean {
  if (!url) return false;
  try {
    const parsed = new URL(url);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

export function classifyNotificationPriority(score?: number | null): {
  band: NotificationPriorityBand;
  label: string;
  tone: 'positive' | 'accent' | 'warning' | 'neutral';
} {
  if (score == null || Number.isNaN(Number(score))) {
    return { band: 'STANDARD', label: 'Update', tone: 'neutral' };
  }
  const value = Number(score);
  if (value >= 90) return { band: 'EXCEPTIONAL', label: 'Exceptional Match', tone: 'positive' };
  if (value >= 80) return { band: 'STRONG', label: 'Strong Match', tone: 'positive' };
  if (value >= 75) return { band: 'GOOD', label: 'Good Match', tone: 'accent' };
  return { band: 'STANDARD', label: 'Qualified Match', tone: 'neutral' };
}

export function getTimeBucket(isoDate: string, now: Date = new Date()): NotificationTimeBucket {
  const created = new Date(isoDate);
  if (Number.isNaN(created.getTime())) return 'Older Updates';

  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const createdMs = created.getTime();
  const dayMs = 86_400_000;

  if (createdMs >= startOfToday) return 'Today';
  if (createdMs >= startOfToday - dayMs) return 'Yesterday';
  if (createdMs >= startOfToday - dayMs * 7) return 'Earlier This Week';
  return 'Older Updates';
}

export function groupNotificationsByTime(
  items: NotificationItem[],
  now: Date = new Date()
): NotificationGroup[] {
  const order: NotificationTimeBucket[] = [
    'Today',
    'Yesterday',
    'Earlier This Week',
    'Older Updates',
  ];
  const buckets = new Map<NotificationTimeBucket, NotificationItem[]>();
  for (const label of order) buckets.set(label, []);

  for (const item of items) {
    const bucket = getTimeBucket(item.createdAt, now);
    buckets.get(bucket)!.push(item);
  }

  return order
    .map((bucket) => {
      const list = buckets.get(bucket)!;
      return {
        bucket,
        items: list,
        unreadCount: list.filter((i) => !i.read).length,
      };
    })
    .filter((g) => g.items.length > 0);
}

export function formatRelativeNotificationTime(iso?: string | null, nowMs: number = Date.now()): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const diffMin = Math.max(0, Math.floor((nowMs - d.getTime()) / 60_000));
  if (diffMin < 1) return 'Just now';
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHours = Math.floor(diffMin / 60);
  if (diffHours < 24) return `${diffHours}h ago`;
  const diffDays = Math.floor(diffHours / 24);
  if (diffDays < 7) return `${diffDays}d ago`;
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
}

export function describeQuietHours(start?: string | null, end?: string | null): string {
  if (!start || !end) return 'Quiet hours are off. Alerts can be delivered at any time.';
  const s = start.slice(0, 5);
  const e = end.slice(0, 5);
  if (s === e) return 'Start and end are equal, so quiet hours are inactive.';
  if (s > e) return `Overnight quiet window: ${s} to ${e} next day (deferred until ${e}).`;
  return `Daily quiet window: ${s} to ${e} (deferred until ${e}).`;
}

export interface SmartCompanyCluster {
  key: string;
  label: string;
  companyName: string | null;
  items: NotificationItem[];
  unreadCount: number;
  highestScore: number | null;
  isCluster: boolean;
}

/**
 * Level-3 smart grouping inside a time bucket: collapses multiple job alerts from
 * the same company into a single compact cluster while keeping security/system
 * alerts isolated and preserving individual read states.
 */
export function clusterNotificationsInBucket(items: NotificationItem[]): SmartCompanyCluster[] {
  const result: SmartCompanyCluster[] = [];
  const companyMap = new Map<string, NotificationItem[]>();

  for (const item of items) {
    const isJobAlert = item.notificationType === 'JOB_MATCH_ALERT' && Boolean(item.payload?.companyName?.trim());
    if (!isJobAlert) {
      result.push({
        key: `single-${item.id}`,
        label: item.payload?.jobTitle || item.title,
        companyName: item.payload?.companyName ?? null,
        items: [item],
        unreadCount: item.read ? 0 : 1,
        highestScore: item.payload?.matchScore ?? null,
        isCluster: false,
      });
      continue;
    }
    const companyKey = item.payload!.companyName!.trim().toLowerCase();
    const list = companyMap.get(companyKey) ?? [];
    list.push(item);
    companyMap.set(companyKey, list);
  }

  for (const [key, list] of companyMap.entries()) {
    const companyName = list[0]!.payload!.companyName!.trim();
    const scores = list
      .map((i) => i.payload?.matchScore)
      .filter((s): s is number => s != null && !Number.isNaN(Number(s)))
      .map(Number);
    const highestScore = scores.length > 0 ? Math.max(...scores) : null;
    result.push({
      key: `company-${key}`,
      label:
        list.length > 1
          ? `${list.length} opportunities at ${companyName}`
          : list[0]!.payload?.jobTitle || list[0]!.title,
      companyName,
      items: list,
      unreadCount: list.filter((i) => !i.read).length,
      highestScore,
      isCluster: list.length > 1,
    });
  }

  return result.sort((a, b) => {
    const scoreDiff = (b.highestScore ?? -1) - (a.highestScore ?? -1);
    if (scoreDiff !== 0) return scoreDiff;
    return b.items[0]!.createdAt.localeCompare(a.items[0]!.createdAt);
  });
}
