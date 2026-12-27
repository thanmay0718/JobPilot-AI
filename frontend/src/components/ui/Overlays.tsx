import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Button } from './Button';
import { CloseIcon } from './Icons';

/* ---------- Modal ---------- */
export interface ModalProps {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  children: ReactNode;
  footer?: ReactNode;
}

export function Modal({ open, onClose, title, description, children, footer }: ModalProps) {
  const previousFocus = useRef<HTMLElement | null>(null);
  const dialogRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    previousFocus.current = document.activeElement as HTMLElement | null;
    dialogRef.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
      previousFocus.current?.focus();
    };
  }, [open, onClose]);

  if (!open) return null;

  return (
    <div
      className="jp-overlay"
      role="presentation"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div
        ref={dialogRef}
        className="jp-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="jp-modal-title"
        tabIndex={-1}
      >
        <div className="jp-modal__header">
          <div>
            <h2 id="jp-modal-title" className="jp-modal__title">{title}</h2>
            {description ? (
              <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                {description}
              </p>
            ) : null}
          </div>
          <Button variant="ghost" size="icon" aria-label="Close dialog" onClick={onClose}>
            <CloseIcon size={16} />
          </Button>
        </div>
        <div>{children}</div>
        {footer ? <div className="jp-modal__footer">{footer}</div> : null}
      </div>
    </div>
  );
}

/* ---------- Dropdown ---------- */
export interface DropdownItem {
  id: string;
  label: string;
  hint?: string;
  danger?: boolean;
  onSelect: () => void;
}

export function Dropdown({ trigger, items, label }: { trigger: ReactNode; items: DropdownItem[]; label: string }) {
  const [open, setOpen] = useState(false);
  const wrapRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    const onClick = (e: MouseEvent) => {
      if (!wrapRef.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    window.addEventListener('mousedown', onClick);
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('mousedown', onClick);
      window.removeEventListener('keydown', onKey);
    };
  }, [open]);

  return (
    <div ref={wrapRef} className="jp-dropdown">
      <div
        onClick={() => setOpen((v) => !v)}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={label}
      >
        {trigger}
      </div>
      {open ? (
        <div className="jp-dropdown__menu" role="menu">
          {items.map((item) => (
            <button
              key={item.id}
              type="button"
              role="menuitem"
              className={`jp-dropdown__item ${item.danger ? 'jp-dropdown__item--danger' : ''}`}
              onClick={() => {
                setOpen(false);
                item.onSelect();
              }}
            >
              <span>{item.label}</span>
              {item.hint ? <span style={{ color: 'var(--text-muted)', fontSize: 'var(--text-label)' }}>{item.hint}</span> : null}
            </button>
          ))}
        </div>
      ) : null}
    </div>
  );
}

/* ---------- Toast ---------- */
export interface ToastMessage {
  id: string;
  text: string;
  tone?: 'default' | 'positive' | 'warning' | 'negative';
}

export function ToastRegion({
  toasts,
  onDismiss,
}: {
  toasts: ToastMessage[];
  onDismiss: (id: string) => void;
}) {
  return (
    <div className="jp-toast-region" aria-live="polite" aria-atomic="true">
      {toasts.map((t) => (
        <div key={t.id} className="jp-toast" role="status">
          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
            <span
              className="jp-dot"
              style={{
                color:
                  t.tone === 'positive'
                    ? 'var(--accent-positive)'
                    : t.tone === 'warning'
                      ? 'var(--accent-warning)'
                      : t.tone === 'negative'
                        ? 'var(--accent-negative)'
                        : 'var(--accent-primary)',
              }}
            />
            {t.text}
          </span>
          <Button variant="ghost" size="icon" aria-label="Dismiss notification" onClick={() => onDismiss(t.id)}>
            <CloseIcon size={14} />
          </Button>
        </div>
      ))}
    </div>
  );
}
