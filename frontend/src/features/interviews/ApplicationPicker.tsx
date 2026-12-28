import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type { ApplicationItem } from '../../api/models';
import { applicationsApi } from '../../api/services';
import { Button } from '../../components/ui/Button';

/**
 * Reusable searchable, debounced, server-side paginated application selector.
 * Never loads an unbounded list; preserves the selected application even when
 * outside the current search page (supports 500+ applications cleanly).
 */
export function ApplicationPicker({
  id,
  label = 'Application',
  value,
  selectedLabel,
  onChange,
  disabled,
}: {
  id: string;
  label?: string;
  value: string;
  selectedLabel?: string;
  onChange: (appId: string, app: ApplicationItem) => void;
  disabled?: boolean;
}) {
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [page, setPage] = useState(0);
  const [items, setItems] = useState<ApplicationItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const reqSeq = useRef(0);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 250);
    return () => window.clearTimeout(t);
  }, [query]);

  const load = useCallback(async () => {
    const seq = ++reqSeq.current;
    setLoading(true);
    setError(null);
    try {
      const res = await applicationsApi.list({
        q: debouncedQuery || undefined,
        page,
        size: 10,
        sort: 'updatedAt,desc',
      });
      if (seq !== reqSeq.current) return;
      setItems(res.content ?? []);
      setTotalElements(res.totalElements ?? 0);
      setTotalPages(Math.max(1, res.totalPages ?? 1));
    } catch (err) {
      if (seq !== reqSeq.current) return;
      setError(err instanceof ApiError ? err.message : 'Unable to load applications.');
    } finally {
      if (seq === reqSeq.current) setLoading(false);
    }
  }, [debouncedQuery, page]);

  useEffect(() => {
    void load();
  }, [load]);

  const selectedInPage = items.some((a) => a.id === value);

  return (
    <div className="jp-field">
      <label htmlFor={id} className="jp-field__label">
        {label} <span style={{ color: 'var(--text-muted)', fontWeight: 400 }}>({totalElements} total)</span>
      </label>
      <input
        id={`${id}-search`}
        className="jp-input"
        placeholder="Search by company, job title, or reference..."
        aria-label={`Search ${label.toLowerCase()} by company, job title, or reference`}
        value={query}
        disabled={disabled}
        onChange={(e) => setQuery(e.target.value)}
        style={{ marginBottom: 6 }}
      />
      <select
        id={id}
        className="jp-select"
        value={value}
        disabled={disabled || loading}
        onChange={(e) => {
          const found = items.find((a) => a.id === e.target.value);
          if (found) onChange(found.id, found);
        }}
      >
        {!value ? <option value="">Select an application...</option> : null}
        {value && !selectedInPage ? (
          <option value={value}>{selectedLabel || 'Selected application'}</option>
        ) : null}
        {items.map((a) => (
          <option key={a.id} value={a.id}>
            {a.snapshotCompanyName || 'Employer'} — {a.snapshotJobTitle || 'Role'}
          </option>
        ))}
      </select>
      {error ? (
        <div className="jp-row-between" style={{ marginTop: 4, fontSize: '0.75rem', color: 'var(--accent-negative)' }}>
          <span>{error}</span>
          <Button variant="ghost" size="sm" onClick={() => void load()}>Retry</Button>
        </div>
      ) : totalPages > 1 ? (
        <div className="jp-row-between" style={{ marginTop: 4, fontSize: '0.74rem', color: 'var(--text-muted)' }}>
          <span>Page {page + 1} of {totalPages}</span>
          <div className="jp-row" style={{ gap: 4 }}>
            <Button variant="ghost" size="sm" disabled={page <= 0 || loading} onClick={() => setPage((p) => p - 1)}>
              Prev
            </Button>
            <Button variant="ghost" size="sm" disabled={page + 1 >= totalPages || loading} onClick={() => setPage((p) => p + 1)}>
              Next
            </Button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
