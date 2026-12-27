import type { ReactNode } from 'react';
import { Button } from './Button';
import { UploadIcon } from './Icons';

export type BadgeTone = 'neutral' | 'positive' | 'warning' | 'negative' | 'accent';

export function Badge({ tone = 'neutral', dot = false, children }: { tone?: BadgeTone; dot?: boolean; children: ReactNode }) {
  return (
    <span className={`jp-badge ${tone !== 'neutral' ? `jp-badge--${tone}` : ''}`}>
      {dot ? <span className="jp-dot" aria-hidden="true" /> : null}
      {children}
    </span>
  );
}

export function StatCard({
  label,
  value,
  meta,
  positive = false,
}: {
  label: string;
  value: string | number;
  meta: string;
  positive?: boolean;
}) {
  return (
    <div className="jp-card jp-stat">
      <span className="jp-stat__label">{label}</span>
      <span className="jp-stat__value">{value}</span>
      <span className={`jp-stat__meta ${positive ? 'jp-stat__meta--positive' : ''}`}>{meta}</span>
    </div>
  );
}

export function ProgressBar({ value, tone = 'accent' }: { value: number; tone?: 'accent' | 'positive' | 'warning' }) {
  const clamped = Math.max(0, Math.min(100, value));
  const bg =
    tone === 'positive'
      ? 'var(--accent-positive)'
      : tone === 'warning'
        ? 'var(--accent-warning)'
        : 'var(--accent-primary)';
  return (
    <div className="jp-progress" role="progressbar" aria-valuenow={clamped} aria-valuemin={0} aria-valuemax={100}>
      <div className="jp-progress__fill" style={{ width: `${clamped}%`, background: bg }} />
    </div>
  );
}

export function SegmentedControl<T extends string>({
  options,
  value,
  onChange,
  label,
}: {
  options: { value: T; label: string }[];
  value: T;
  onChange: (value: T) => void;
  label: string;
}) {
  return (
    <div className="jp-segmented" role="tablist" aria-label={label}>
      {options.map((opt) => (
        <button
          key={opt.value}
          type="button"
          role="tab"
          aria-selected={opt.value === value}
          data-active={opt.value === value}
          className="jp-segmented__item"
          onClick={() => onChange(opt.value)}
        >
          {opt.label}
        </button>
      ))}
    </div>
  );
}

export function ToggleSwitch({
  checked,
  onChange,
  label,
}: {
  checked: boolean;
  onChange: (next: boolean) => void;
  label: string;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      className="jp-switch"
      onClick={() => onChange(!checked)}
      style={{ background: 'transparent', border: 0, padding: 0 }}
    >
      <span className="jp-switch__track" data-checked={checked}>
        <span className="jp-switch__thumb" />
      </span>
      <span>{label}</span>
    </button>
  );
}

export function Avatar({ initials, label }: { initials: string; label?: string }) {
  return (
    <span className="jp-avatar" role="img" aria-label={label ?? initials}>
      {initials}
    </span>
  );
}

export function Skeleton({ width = '100%', height = 16 }: { width?: string | number; height?: number }) {
  return <div className="jp-skeleton" style={{ width, height }} aria-hidden="true" />;
}

export function EmptyState({
  title,
  description,
  actionLabel,
  onAction,
}: {
  title: string;
  description: string;
  actionLabel?: string;
  onAction?: () => void;
}) {
  return (
    <div className="jp-state-box">
      <h3 className="jp-state-box__title">{title}</h3>
      <p className="jp-state-box__desc">{description}</p>
      {actionLabel && onAction ? (
        <Button variant="secondary" size="sm" onClick={onAction}>
          {actionLabel}
        </Button>
      ) : null}
    </div>
  );
}

export function ErrorState({
  title,
  description,
  onRetry,
}: {
  title: string;
  description: string;
  onRetry?: () => void;
}) {
  return (
    <div className="jp-state-box" style={{ borderColor: 'rgba(255,69,58,0.3)' }}>
      <Badge tone="negative" dot>Action Needed</Badge>
      <h3 className="jp-state-box__title">{title}</h3>
      <p className="jp-state-box__desc">{description}</p>
      {onRetry ? (
        <Button variant="destructive" size="sm" onClick={onRetry}>
          Retry Request
        </Button>
      ) : null}
    </div>
  );
}

export function UploadZone({ label, hint }: { label: string; hint: string }) {
  return (
    <label className="jp-dropzone">
      <input type="file" accept=".pdf,.docx" className="jp-sr-only" />
      <UploadIcon size={20} style={{ color: 'var(--text-secondary)' }} />
      <span style={{ fontSize: 'var(--text-support)', fontWeight: 500, color: 'var(--text-primary)' }}>{label}</span>
      <span style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>{hint}</span>
    </label>
  );
}

export function Pagination({
  page,
  totalPages,
  onChange,
}: {
  page: number;
  totalPages: number;
  onChange: (next: number) => void;
}) {
  return (
    <div className="jp-pagination">
      <span className="jp-tabular">
        Page {page} of {totalPages}
      </span>
      <div className="jp-row">
        <Button variant="secondary" size="sm" disabled={page <= 1} onClick={() => onChange(page - 1)}>
          Previous
        </Button>
        <Button variant="secondary" size="sm" disabled={page >= totalPages} onClick={() => onChange(page + 1)}>
          Next
        </Button>
      </div>
    </div>
  );
}
