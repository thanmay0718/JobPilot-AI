export interface MatchRingProps {
  score: number;
  size?: number;
  strokeWidth?: number;
  label?: string;
}

export function MatchRing({
  score,
  size = 78,
  strokeWidth = 6,
  label = 'match',
}: MatchRingProps) {
  const clamped = Math.max(0, Math.min(100, score));
  const radius = (size - strokeWidth) / 2;
  const circumference = 2 * Math.PI * radius;
  const offset = circumference * (1 - clamped / 100);

  const color =
    clamped >= 80
      ? 'var(--accent-positive)'
      : clamped >= 60
        ? 'var(--accent-primary)'
        : 'var(--accent-warning)';

  return (
    <div
      className="jp-ring"
      style={{ width: size, height: size }}
      role="img"
      aria-label={`${Math.round(clamped)} percent ${label}`}
    >
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} aria-hidden="true">
        <circle
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke="rgba(255,255,255,0.09)"
          strokeWidth={strokeWidth}
        />
        <circle
          className="jp-ring__progress"
          cx={size / 2}
          cy={size / 2}
          r={radius}
          fill="none"
          stroke={color}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={offset}
        />
      </svg>
      <div className="jp-ring__center">
        <span className="jp-ring__value">{Math.round(clamped)}%</span>
        <span className="jp-ring__label">{label}</span>
      </div>
    </div>
  );
}
