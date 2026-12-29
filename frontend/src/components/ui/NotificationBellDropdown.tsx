import { useEffect, useRef, useState } from 'react';
import { Button } from './Button';
import { BellIcon } from './Icons';
import { Badge } from './Primitives';
import { useNotifications } from '../../state/NotificationContext';
import {
  classifyNotificationPriority,
  formatRelativeNotificationTime,
} from '../../features/notifications/notificationUtils';

export function NotificationBellDropdown({
  onViewAll,
  onOpenPreferences,
}: {
  onViewAll: () => void;
  onOpenPreferences: () => void;
}) {
  const { unreadCount, recent, loadingRecent, refreshRecent, markAsRead, markAllAsRead } = useNotifications();
  const [open, setOpen] = useState(false);
  const wrapRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    void refreshRecent();

    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    const onPointerDown = (e: MouseEvent) => {
      if (wrapRef.current && !wrapRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    document.addEventListener('mousedown', onPointerDown);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      document.removeEventListener('mousedown', onPointerDown);
    };
  }, [open, refreshRecent]);

  return (
    <div ref={wrapRef} style={{ position: 'relative' }}>
      <Button
        variant="ghost"
        size="icon"
        aria-label={`Notifications${unreadCount > 0 ? `, ${unreadCount} unread` : ''}`}
        aria-expanded={open}
        aria-haspopup="dialog"
        onClick={() => setOpen((v) => !v)}
        style={{ position: 'relative' }}
      >
        <BellIcon size={17} />
        {unreadCount > 0 ? (
          <span
            className="jp-tabular"
            style={{
              position: 'absolute',
              top: 4,
              right: 4,
              minWidth: 16,
              height: 16,
              padding: '0 4px',
              borderRadius: 999,
              background: 'var(--accent-primary)',
              color: '#fff',
              fontSize: '0.625rem',
              fontWeight: 700,
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              lineHeight: 1,
            }}
          >
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        ) : null}
      </Button>

      {open ? (
        <div
          role="dialog"
          aria-label="Recent notifications"
          className="jp-card jp-card--elevated"
          style={{
            position: 'absolute',
            top: 'calc(100% + 10px)',
            right: 0,
            width: 'min(380px, calc(100vw - 24px))',
            padding: 0,
            zIndex: 80,
            overflow: 'hidden',
            boxShadow: '0 18px 48px rgba(0, 0, 0, 0.55)',
          }}
        >
          <div
            className="jp-row-between"
            style={{ padding: '12px 14px', borderBottom: '1px solid var(--border-subtle)' }}
          >
            <div className="jp-row" style={{ gap: 8 }}>
              <strong style={{ fontSize: '0.9rem', color: 'var(--text-primary)' }}>Notifications</strong>
              {unreadCount > 0 ? <Badge tone="accent">{unreadCount} unread</Badge> : null}
            </div>
            {unreadCount > 0 ? (
              <Button variant="ghost" size="sm" onClick={() => void markAllAsRead()}>
                Mark all read
              </Button>
            ) : null}
          </div>

          <div style={{ maxHeight: 340, overflowY: 'auto' }}>
            {loadingRecent && recent.length === 0 ? (
              <p style={{ padding: 18, fontSize: 'var(--text-support)', color: 'var(--text-muted)', textAlign: 'center' }}>
                Loading updates…
              </p>
            ) : recent.length === 0 ? (
              <p style={{ padding: 22, fontSize: 'var(--text-support)', color: 'var(--text-secondary)', textAlign: 'center' }}>
                You’re all caught up. Qualified match alerts will appear here.
              </p>
            ) : (
              recent.map((item) => {
                const score = item.payload?.matchScore ?? null;
                const priority = classifyNotificationPriority(score);
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => {
                      if (!item.read) void markAsRead(item.id);
                      setOpen(false);
                      onViewAll();
                    }}
                    style={{
                      width: '100%',
                      textAlign: 'left',
                      background: item.read ? 'transparent' : 'rgba(10, 132, 255, 0.06)',
                      border: 'none',
                      borderBottom: '1px solid var(--border-subtle)',
                      padding: '12px 14px',
                      cursor: 'pointer',
                      display: 'block',
                    }}
                  >
                    <div className="jp-row-between" style={{ gap: 8, alignItems: 'flex-start' }}>
                      <div style={{ minWidth: 0 }}>
                        <div className="jp-row" style={{ gap: 6 }}>
                          {!item.read ? (
                            <span
                              aria-label="Unread"
                              style={{
                                width: 6,
                                height: 6,
                                borderRadius: 99,
                                background: 'var(--accent-primary)',
                                flexShrink: 0,
                              }}
                            />
                          ) : null}
                          <span
                            style={{
                              fontSize: '0.84rem',
                              fontWeight: item.read ? 500 : 600,
                              color: 'var(--text-primary)',
                              whiteSpace: 'nowrap',
                              overflow: 'hidden',
                              textOverflow: 'ellipsis',
                            }}
                          >
                            {item.payload?.jobTitle || item.title}
                          </span>
                        </div>
                        <p style={{ marginTop: 2, fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
                          {item.payload?.companyName || item.body}
                        </p>
                      </div>
                      <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                        {formatRelativeNotificationTime(item.createdAt)}
                      </span>
                    </div>
                    {score != null ? (
                      <div style={{ marginTop: 6 }}>
                        <Badge tone={priority.tone}>
                          {Math.round(Number(score))}% · {priority.label}
                        </Badge>
                      </div>
                    ) : null}
                  </button>
                );
              })
            )}
          </div>

          <div
            className="jp-row-between"
            style={{ padding: '10px 14px', background: 'var(--surface-elevated)', gap: 8 }}
          >
            <Button
              variant="ghost"
              size="sm"
              onClick={() => {
                setOpen(false);
                onOpenPreferences();
              }}
            >
              Preferences
            </Button>
            <Button
              variant="secondary"
              size="sm"
              onClick={() => {
                setOpen(false);
                onViewAll();
              }}
            >
              View all notifications
            </Button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
