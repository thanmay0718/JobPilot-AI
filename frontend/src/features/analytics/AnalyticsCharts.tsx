import { useState } from 'react';
import type {
  AnalyticsCalendarDay,
  AnalyticsMilestoneCount,
  AnalyticsSkillDemandItem,
  AnalyticsTimelineBucket,
  AnalyticsTrendPoint,
} from '../../api/models';
import { computeCalendarIntensity, formatShortDate } from './analyticsUtils';

export function SparklineChart({ points, color = '#0A84FF' }: { points: AnalyticsTrendPoint[]; color?: string }) {
  if (!points || points.length < 2) return null;
  const w = 120;
  const h = 28;
  const max = Math.max(1, ...points.map((p) => p.value));
  const coords = points.map((p, i) => {
    const x = (i / (points.length - 1)) * w;
    const y = h - 3 - (p.value / max) * (h - 6);
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  });
  const areaPath = `M 0,${h} L ${coords.join(' L ')} L ${w},${h} Z`;
  const linePath = `M ${coords.join(' L ')}`;

  return (
    <svg width={w} height={h} viewBox={`0 0 ${w} ${h}`} aria-hidden="true" style={{ display: 'block', opacity: 0.92 }}>
      <path d={areaPath} fill={color} fillOpacity={0.14} />
      <path d={linePath} fill="none" stroke={color} strokeWidth={1.6} strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

export function AreaTimelineChart({
  buckets,
  showPrevious,
}: {
  buckets: AnalyticsTimelineBucket[];
  showPrevious: boolean;
}) {
  const [selectedIdx, setSelectedIdx] = useState<number | null>(null);

  if (!buckets.length) {
    return <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', margin: 0 }}>No timeline points available for this selection.</p>;
  }

  const width = 680;
  const height = 220;
  const padLeft = 34;
  const padRight = 16;
  const padTop = 18;
  const padBottom = 28;
  const plotW = width - padLeft - padRight;
  const plotH = height - padTop - padBottom;

  const maxVal = Math.max(
    1,
    ...buckets.map((b) => Math.max(b.currentCount, showPrevious ? b.previousCount : 0))
  );

  const xAt = (i: number) => (buckets.length === 1 ? padLeft + plotW / 2 : padLeft + (i / (buckets.length - 1)) * plotW);
  const yAt = (v: number) => padTop + plotH - (v / maxVal) * plotH;

  const curPts = buckets.map((b, i) => `${xAt(i).toFixed(1)},${yAt(b.currentCount).toFixed(1)}`);
  const prevPts = buckets.map((b, i) => `${xAt(i).toFixed(1)},${yAt(b.previousCount).toFixed(1)}`);
  const curLine = `M ${curPts.join(' L ')}`;
  const curArea = `M ${xAt(0).toFixed(1)},${(padTop + plotH).toFixed(1)} L ${curPts.join(' L ')} L ${xAt(buckets.length - 1).toFixed(1)},${(padTop + plotH).toFixed(1)} Z`;

  const yTicks = [0, Math.round(maxVal / 2), maxVal].filter((v, idx, arr) => arr.indexOf(v) === idx);
  const xLabelStep = Math.max(1, Math.ceil(buckets.length / 7));
  const active = selectedIdx !== null ? buckets[selectedIdx] : buckets[buckets.length - 1];

  return (
    <div className="jp-analytics__chart-wrap">
      <svg
        viewBox={`0 0 ${width} ${height}`}
        className="jp-analytics__chart-svg"
        role="img"
        aria-label="Application submission timeline chart"
      >
        <defs>
          <linearGradient id="jp-area-blue" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#0A84FF" stopOpacity="0.34" />
            <stop offset="100%" stopColor="#0A84FF" stopOpacity="0.02" />
          </linearGradient>
        </defs>

        {yTicks.map((tick) => {
          const y = yAt(tick);
          return (
            <g key={tick}>
              <line
                x1={padLeft}
                y1={y}
                x2={width - padRight}
                y2={y}
                stroke="rgba(255,255,255,0.06)"
                strokeDasharray="3 4"
              />
              <text x={padLeft - 8} y={y + 4} textAnchor="end" fontSize="10" fill="rgba(255,255,255,0.45)">
                {tick}
              </text>
            </g>
          );
        })}

        {showPrevious && buckets.length > 1 ? (
          <path
            d={`M ${prevPts.join(' L ')}`}
            fill="none"
            stroke="rgba(255,255,255,0.32)"
            strokeWidth={1.5}
            strokeDasharray="4 4"
          />
        ) : null}

        <path d={curArea} fill="url(#jp-area-blue)" />
        <path d={curLine} fill="none" stroke="#0A84FF" strokeWidth={2.2} strokeLinecap="round" strokeLinejoin="round" />

        {buckets.map((b, i) => {
          const x = xAt(i);
          const y = yAt(b.currentCount);
          const isSel = selectedIdx === i;
          return (
            <g key={`${b.startDate}-${i}`}>
              {i % xLabelStep === 0 || i === buckets.length - 1 ? (
                <text x={x} y={height - 8} textAnchor="middle" fontSize="10" fill="rgba(255,255,255,0.45)">
                  {b.label}
                </text>
              ) : null}
              <circle
                cx={x}
                cy={y}
                r={isSel ? 5 : 2.6}
                fill={isSel ? '#ffffff' : '#0A84FF'}
                stroke={isSel ? '#0A84FF' : 'none'}
                strokeWidth={2}
              />
              <rect
                x={x - Math.max(8, plotW / Math.max(1, buckets.length * 2))}
                y={padTop}
                width={Math.max(16, plotW / Math.max(1, buckets.length))}
                height={plotH}
                fill="transparent"
                tabIndex={0}
                aria-label={`${b.label}: ${b.currentCount} submitted${showPrevious ? `, previous ${b.previousCount}` : ''}`}
                onMouseEnter={() => setSelectedIdx(i)}
                onFocus={() => setSelectedIdx(i)}
                onClick={() => setSelectedIdx(i)}
              />
            </g>
          );
        })}
      </svg>

      {active ? (
        <div className="jp-analytics__tooltip">
          <span>
            <strong>{active.label}</strong> ({formatShortDate(active.startDate)})
          </span>
          <span style={{ color: '#6ab6ff' }}>Current: {active.currentCount}</span>
          {showPrevious ? <span style={{ color: 'var(--text-secondary)' }}>Previous: {active.previousCount}</span> : null}
        </div>
      ) : null}
    </div>
  );
}

const MILESTONE_COLORS: Record<string, string> = {
  SUBMITTED: '#0A84FF',
  SHORTLISTED: '#5E5CE6',
  ASSESSMENT: '#FF9F0A',
  INTERVIEW: '#30D158',
  OFFER: '#32D74B',
  OFFER_ACCEPTED: '#64D2FF',
};

export function MilestoneBars({ milestones }: { milestones: AnalyticsMilestoneCount[] }) {
  return (
    <div className="jp-analytics__bars" role="list" aria-label="Explicit application milestones">
      {milestones.map((m) => {
        const widthPct = m.denominator > 0 ? Math.min(100, Math.max(0, m.rate)) : 0;
        const color = MILESTONE_COLORS[m.milestone] ?? '#0A84FF';
        return (
          <div key={m.milestone} className="jp-analytics__bar-row" role="listitem">
            <div className="jp-analytics__bar-head">
              <span style={{ color: 'var(--text-primary)', fontWeight: 500 }}>{m.label}</span>
              <span style={{ color: 'var(--text-secondary)', fontVariantNumeric: 'tabular-nums' }}>
                <strong style={{ color: 'var(--text-primary)' }}>{m.count}</strong>
                {m.denominator > 0 ? ` / ${m.denominator} (${m.rate.toFixed(1)}%)` : ' (no submissions)'}
              </span>
            </div>
            <div className="jp-analytics__bar-track">
              <div className="jp-analytics__bar-fill" style={{ width: `${widthPct}%`, background: color }} />
            </div>
            <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{m.evidenceNote}</span>
          </div>
        );
      })}
    </div>
  );
}

export interface DonutSlice {
  label: string;
  value: number;
  color: string;
}

export function OutcomeDonutChart({ slices, centerLabel }: { slices: DonutSlice[]; centerLabel: string }) {
  const total = slices.reduce((sum, s) => sum + s.value, 0);
  const r = 54;
  const c = 2 * Math.PI * r;
  let cumulative = 0;

  return (
    <div className="jp-analytics__donut-layout">
      <svg width="144" height="144" viewBox="0 0 144 144" role="img" aria-label={`${centerLabel}: ${total} total`}>
        <circle cx="72" cy="72" r={r} fill="none" stroke="rgba(255,255,255,0.06)" strokeWidth="16" />
        {total > 0
          ? slices
              .filter((s) => s.value > 0)
              .map((s) => {
                const len = (s.value / total) * c;
                const offset = -cumulative;
                cumulative += len;
                return (
                  <circle
                    key={s.label}
                    cx="72"
                    cy="72"
                    r={r}
                    fill="none"
                    stroke={s.color}
                    strokeWidth="16"
                    strokeDasharray={`${len.toFixed(2)} ${(c - len).toFixed(2)}`}
                    strokeDashoffset={offset.toFixed(2)}
                    transform="rotate(-90 72 72)"
                  />
                );
              })
          : null}
        <text x="72" y="68" textAnchor="middle" fill="#FFFFFF" fontSize="22" fontWeight="600">
          {total}
        </text>
        <text x="72" y="86" textAnchor="middle" fill="rgba(255,255,255,0.52)" fontSize="10">
          {centerLabel}
        </text>
      </svg>

      <div className="jp-analytics__legend">
        {slices.map((s) => {
          const pct = total > 0 ? ((s.value / total) * 100).toFixed(1) : '0.0';
          return (
            <div key={s.label} className="jp-analytics__legend-row">
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, color: 'var(--text-secondary)' }}>
                <span className="jp-analytics__swatch" style={{ background: s.color }} />
                {s.label}
              </span>
              <span style={{ color: 'var(--text-primary)', fontVariantNumeric: 'tabular-nums' }}>
                {s.value} <span style={{ color: 'var(--text-muted)', fontSize: '0.72rem' }}>({pct}%)</span>
              </span>
            </div>
          );
        })}
      </div>
    </div>
  );
}

export function ActivityCalendarHeatmap({ days }: { days: AnalyticsCalendarDay[] }) {
  const [selected, setSelected] = useState<AnalyticsCalendarDay | null>(null);
  const max = Math.max(0, ...days.map((d) => d.count));

  if (!days.length) {
    return <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', margin: 0 }}>No calendar data yet.</p>;
  }

  const active = selected ?? days[days.length - 1];

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      <div className="jp-analytics__heatmap" role="grid" aria-label="Application submission calendar heatmap">
        {days.map((day) => {
          const level = computeCalendarIntensity(day.count, max);
          return (
            <button
              key={day.date}
              type="button"
              className="jp-analytics__heat-cell"
              data-level={level}
              aria-label={`${formatShortDate(day.date)}: ${day.count} submitted`}
              title={`${formatShortDate(day.date)}: ${day.count} submitted`}
              onClick={() => setSelected(day)}
              onFocus={() => setSelected(day)}
            />
          );
        })}
      </div>

      <div className="jp-analytics__tooltip">
        <span>{active ? formatShortDate(active.date) : '—'}</span>
        <span style={{ color: '#6ab6ff' }}>
          {active ? `${active.count} application${active.count === 1 ? '' : 's'} submitted` : ''}
        </span>
      </div>
    </div>
  );
}

export function SkillDemandBars({ items, maxItems = 10 }: { items: AnalyticsSkillDemandItem[]; maxItems?: number }) {
  const sliced = items.slice(0, maxItems);
  const maxTotal = Math.max(1, ...sliced.map((i) => i.totalDistinctJobs));

  if (!sliced.length) {
    return <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', margin: 0 }}>No skill evidence available for the selected filters.</p>;
  }

  return (
    <div className="jp-analytics__bars">
      {sliced.map((item) => {
        const matchedW = (item.matchedInJobs / maxTotal) * 100;
        const missingReqW = (item.missingRequiredInJobs / maxTotal) * 100;
        const missingPrefW = (item.missingPreferredInJobs / maxTotal) * 100;
        return (
          <div key={item.skillKey} className="jp-analytics__bar-row">
            <div className="jp-analytics__bar-head">
              <span style={{ fontWeight: 500, color: 'var(--text-primary)' }}>{item.skillName}</span>
              <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', fontVariantNumeric: 'tabular-nums' }}>
                {item.matchedInJobs} matched · {item.missingRequiredInJobs} missing req · {item.totalDistinctJobs} jobs
              </span>
            </div>
            <div className="jp-analytics__bar-track" style={{ display: 'flex' }}>
              <div style={{ width: `${matchedW}%`, background: '#30D158', height: '100%' }} title={`Matched: ${item.matchedInJobs}`} />
              <div style={{ width: `${missingReqW}%`, background: '#FF453A', height: '100%' }} title={`Missing required: ${item.missingRequiredInJobs}`} />
              <div style={{ width: `${missingPrefW}%`, background: '#FF9F0A', height: '100%' }} title={`Missing preferred: ${item.missingPreferredInJobs}`} />
            </div>
          </div>
        );
      })}
    </div>
  );
}
