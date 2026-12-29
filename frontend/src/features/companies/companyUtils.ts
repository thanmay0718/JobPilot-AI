/**
 * Pure, testable helpers for Company Intelligence directory and profile screens.
 */

export function companyProfileId(path: string): string | null {
  const match = /^\/companies\/([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})\/?$/i.exec(path);
  return match?.[1] ?? null;
}

export function getCompanyInitials(name: string | null | undefined): string {
  if (!name) return 'CO';
  const words = name
    .trim()
    .split(/\s+/)
    .filter((w) => /[A-Za-z0-9]/.test(w));
  if (words.length === 0) return 'CO';
  if (words.length === 1) return words[0]!.slice(0, 2).toUpperCase();
  return `${words[0]![0] ?? ''}${words[1]![0] ?? ''}`.toUpperCase();
}

export function formatBestMatchScore(score: number | null | undefined, analyzedCount: number): string {
  if (analyzedCount <= 0 || score === null || score === undefined || !Number.isFinite(score)) {
    return 'Not analyzed';
  }
  return `${score.toFixed(score % 1 === 0 ? 0 : 1)}%`;
}

export function isSafeExternalUrl(raw: string | null | undefined): boolean {
  if (!raw) return false;
  try {
    const parsed = new URL(raw);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

export function buildCompanyQueryString(params: {
  q?: string;
  industry?: string;
  sizeCategory?: string;
  location?: string;
  workMode?: string;
  employmentType?: string;
  fresherOnly?: boolean;
  hasOpenings?: boolean;
  hasQualifiedMatches?: boolean;
  previouslyApplied?: boolean;
  hasSavedJobs?: boolean;
  sortBy?: string;
  page?: number;
  size?: number;
}): string {
  const qs = new URLSearchParams();
  if (params.q?.trim()) qs.set('q', params.q.trim());
  if (params.industry) qs.set('industry', params.industry);
  if (params.sizeCategory) qs.set('sizeCategory', params.sizeCategory);
  if (params.location?.trim()) qs.set('location', params.location.trim());
  if (params.workMode) qs.set('workMode', params.workMode);
  if (params.employmentType) qs.set('employmentType', params.employmentType);
  if (params.fresherOnly) qs.set('fresherOnly', 'true');
  if (params.hasOpenings) qs.set('hasOpenings', 'true');
  if (params.hasQualifiedMatches) qs.set('hasQualifiedMatches', 'true');
  if (params.previouslyApplied) qs.set('previouslyApplied', 'true');
  if (params.hasSavedJobs) qs.set('hasSavedJobs', 'true');
  if (params.sortBy) qs.set('sortBy', params.sortBy);
  qs.set('page', String(params.page ?? 0));
  qs.set('size', String(params.size ?? 12));
  return qs.toString();
}
