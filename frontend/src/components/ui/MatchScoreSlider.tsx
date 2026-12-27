import { useState, useEffect } from 'react';
import { Button } from './Button';

/**
 * Accessible, deterministic minimum match score selector (0-100 integer).
 * Eliminates native number-input scroll/wheel bugs while keeping minus, plus,
 * horizontal slider, and direct entry strictly synchronized.
 */
export function MatchScoreSlider({
  value,
  onChange,
  id = 'min-match-score',
}: {
  value: number;
  onChange: (next: number) => void;
  id?: string;
}) {
  const clamped = Math.max(0, Math.min(100, Math.round(Number.isFinite(value) ? value : 70)));
  const [draft, setDraft] = useState(String(clamped));

  useEffect(() => {
    setDraft(String(clamped));
  }, [clamped]);

  const commit = (next: number) => {
    const safe = Math.max(0, Math.min(100, Math.round(next)));
    onChange(safe);
    setDraft(String(safe));
  };

  return (
    <div className="jp-stack" style={{ gap: 10 }}>
      <div className="jp-row-between">
        <label htmlFor={id} className="jp-field__label">
          Minimum match score
        </label>
        <span className="jp-tabular" style={{ fontSize: '1.1rem', fontWeight: 600, color: 'var(--text-primary)' }}>
          {clamped}%
        </span>
      </div>

      <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
        <Button
          variant="secondary"
          size="icon"
          aria-label="Decrease minimum match score by 1 percent"
          disabled={clamped <= 0}
          onClick={() => commit(clamped - 1)}
        >
          −
        </Button>

        <input
          id={id}
          type="range"
          min={0}
          max={100}
          step={1}
          value={clamped}
          aria-valuetext={`${clamped} percent`}
          onChange={(e) => commit(Number(e.target.value))}
          style={{
            flex: 1,
            accentColor: 'var(--accent-primary)',
            cursor: 'pointer',
            height: 6,
          }}
        />

        <Button
          variant="secondary"
          size="icon"
          aria-label="Increase minimum match score by 1 percent"
          disabled={clamped >= 100}
          onClick={() => commit(clamped + 1)}
        >
          +
        </Button>

        <input
          type="text"
          inputMode="numeric"
          pattern="[0-9]*"
          aria-label="Enter minimum match score percentage"
          className="jp-input jp-tabular"
          style={{ width: 64, textAlign: 'center', padding: '0 8px' }}
          value={draft}
          onChange={(e) => {
            const raw = e.target.value.replace(/[^0-9]/g, '');
            setDraft(raw);
            if (raw !== '') {
              const n = Number(raw);
              if (Number.isFinite(n)) onChange(Math.max(0, Math.min(100, n)));
            }
          }}
          onBlur={() => {
            const n = draft === '' ? clamped : Number(draft);
            commit(Number.isFinite(n) ? n : clamped);
          }}
        />
      </div>

      <p className="jp-field__hint">
        Only recommend opportunities meeting this minimum match score and eligibility rules. Lowering this threshold may increase how many jobs qualify.
      </p>
    </div>
  );
}
