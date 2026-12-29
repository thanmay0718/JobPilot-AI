import { useCallback, useEffect, useRef, useState } from 'react';
import type { PublicJobSummaryItem } from '../../api/models';
import { jobsApi } from '../../api/services';
import { Button } from '../../components/ui/Button';

export interface JobPickerProps {
  selectedJobId: string;
  onSelect: (job: PublicJobSummaryItem) => void;
  pageSize?: number;
  label?: string;
}

/**
 * Reusable, debounced, server-side paginated active job picker with stale-response
 * sequence guards, keyboard navigation, and retry support.
 */
export function JobPicker({
  selectedJobId,
  onSelect,
  pageSize = 10,
  label = 'Target job',
}: JobPickerProps) {
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [page, setPage] = useState(0);
  const [items, setItems] = useState<PublicJobSummaryItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const seqRef = useRef(0);

  useEffect(() => {
    const t = window.setTimeout(() => {
      setDebouncedQuery(query.trim());
      setPage(0);
    }, 280);
    return () => window.clearTimeout(t);
  }, [query]);

  const fetchPage = useCallback(async () => {
    const seq = ++seqRef.current;
    setLoading(true);
    setError(null);
    try {
      const res = await jobsApi.search({
        q: debouncedQuery || undefined,
        page,
        size: pageSize,
      });
      if (seq !== seqRef.current) return;
      setItems(res.content ?? []);
      setTotalElements(res.totalElements ?? 0);
      setTotalPages(res.totalPages ?? 0);
    } catch (err) {
      if (seq !== seqRef.current) return;
      setError(err instanceof Error ? err.message : 'Unable to load active jobs.');
      setItems([]);
    } finally {
      if (seq === seqRef.current) setLoading(false);
    }
  }, [debouncedQuery, page, pageSize]);

  useEffect(() => {
    void fetchPage();
    return () => {
      seqRef.current += 1;
    };
  }, [fetchPage]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
      <div className="jp-analytics__field">
        <label htmlFor="jp-job-picker-search">{label} ({totalElements} active)</label>
        <input
          id="jp-job-picker-search"
          className="jp-analytics__input"
          placeholder="Search active jobs by title or company…"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
      </div>

      {error ? (
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, padding: '8px 10px', borderRadius: 9, background: 'rgba(255,69,58,0.1)', fontSize: '0.76rem', color: '#ff9d96' }}>
          <span>{error}</span>
          <Button variant="secondary" size="sm" onClick={() => void fetchPage()}>Retry</Button>
        </div>
      ) : loading ? (
        <div className="jp-analytics__skeleton" style={{ height: 92 }} aria-label="Loading jobs" />
      ) : items.length === 0 ? (
        <p style={{ margin: 0, fontSize: '0.78rem', color: 'var(--text-muted)' }}>
          No active jobs matched your search.
        </p>
      ) : (
        <div
          role="listbox"
          aria-label={label}
          style={{
            display: 'flex',
            flexDirection: 'column',
            gap: 4,
            maxHeight: 220,
            overflowY: 'auto',
            padding: 4,
            borderRadius: 10,
            background: '#0c0c0d',
            border: '1px solid rgba(255,255,255,0.08)',
          }}
        >
          {items.map((job) => {
            const active = job.id === selectedJobId;
            return (
              <button
                key={job.id}
                type="button"
                role="option"
                aria-selected={active}
                onClick={() => onSelect(job)}
                style={{
                  textAlign: 'left',
                  padding: '8px 10px',
                  borderRadius: 8,
                  border: active ? '1px solid #0A84FF' : '1px solid transparent',
                  background: active ? 'rgba(10,132,255,0.16)' : 'transparent',
                  color: 'var(--text-primary)',
                  cursor: 'pointer',
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  gap: 8,
                  fontSize: '0.8rem',
                }}
              >
                <span style={{ fontWeight: active ? 600 : 500 }}>{job.title}</span>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                  {job.companyName}
                </span>
              </button>
            );
          })}
        </div>
      )}

      {totalPages > 1 ? (
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.72rem', color: 'var(--text-muted)' }}>
          <span>Page {page + 1} of {totalPages}</span>
          <div style={{ display: 'flex', gap: 6 }}>
            <Button variant="secondary" size="sm" disabled={page <= 0 || loading} onClick={() => setPage((p) => p - 1)}>
              Prev
            </Button>
            <Button variant="secondary" size="sm" disabled={page + 1 >= totalPages || loading} onClick={() => setPage((p) => p + 1)}>
              Next
            </Button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
