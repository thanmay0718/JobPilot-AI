import { useEffect, useState, type ReactNode } from 'react';
import { Button } from '../components/ui/Button';
import {
  CloseIcon,
  JobPilotMark,
  MenuIcon,
  NavIcon,
  SearchIcon,
  SidebarToggleIcon,
} from '../components/ui/Icons';
import { NotificationBellDropdown } from '../components/ui/NotificationBellDropdown';
import { Dropdown } from '../components/ui/Overlays';
import { Avatar } from '../components/ui/Primitives';
import { NAV_ITEMS, type NavRouteId } from '../types/navigation';

const GROUPS: ('Workspace' | 'Career' | 'System')[] = ['Workspace', 'Career', 'System'];
const MOBILE_DESTINATIONS: NavRouteId[] = ['overview', 'recommended', 'saved', 'applications', 'notifications'];

export interface AppShellProps {
  activeRoute: NavRouteId;
  userName: string;
  userInitials: string;
  userSubtitle: string;
  onSelectRoute: (route: NavRouteId) => void;
  onOpenCommand: () => void;
  onSignOut: () => void;
  onNotify: (text: string) => void;
  children: ReactNode;
}

export function AppShell({
  activeRoute,
  userName,
  userInitials,
  userSubtitle,
  onSelectRoute,
  onOpenCommand,
  onSignOut,
  onNotify,
  children,
}: AppShellProps) {
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);

  const activeItem = NAV_ITEMS.find((i) => i.id === activeRoute) ?? NAV_ITEMS[0]!;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        onOpenCommand();
      }
      if (e.key === 'Escape' && mobileOpen) setMobileOpen(false);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [mobileOpen, onOpenCommand]);

  const renderNavGroups = (showLabels: boolean, onChoose?: () => void) => (
    <nav className="jp-nav" aria-label="Primary navigation">
      {GROUPS.map((group) => (
        <div key={group} className="jp-nav__group">
          {showLabels ? <div className="jp-nav__group-label">{group}</div> : null}
          {NAV_ITEMS.filter((i) => i.group === group).map((item) => (
            <button
              key={item.id}
              type="button"
              className="jp-nav__item"
              data-active={activeRoute === item.id}
              aria-current={activeRoute === item.id ? 'page' : undefined}
              title={!showLabels ? item.label : undefined}
              onClick={() => {
                onSelectRoute(item.id);
                onChoose?.();
              }}
              style={!showLabels ? { justifyContent: 'center', padding: 0 } : undefined}
            >
              <NavIcon id={item.id} size={17} />
              {showLabels ? <span>{item.label}</span> : null}
              {showLabels && item.badge ? <span className="jp-nav__badge">{item.badge}</span> : null}
            </button>
          ))}
        </div>
      ))}
    </nav>
  );

  return (
    <div className="jp-shell">
      <a href="#main-content" className="jp-skip-link">
        Skip to content
      </a>

      {/* Desktop Sidebar */}
      <aside className="jp-sidebar" data-collapsed={collapsed} aria-label="Sidebar">
        <div className="jp-sidebar__brand">
          <div className="jp-brand-lockup">
            <JobPilotMark size={32} />
            {!collapsed ? (
              <div className="jp-brand-text">
                <span className="jp-brand-name">JobPilot AI</span>
                <span className="jp-brand-tag">Career Intelligence</span>
              </div>
            ) : null}
          </div>
          {!collapsed ? (
            <Button
              variant="ghost"
              size="icon"
              aria-label="Collapse sidebar"
              onClick={() => setCollapsed(true)}
            >
              <SidebarToggleIcon collapsed={false} />
            </Button>
          ) : null}
        </div>

        {collapsed ? (
          <div style={{ display: 'flex', justifyContent: 'center', marginBottom: 12 }}>
            <Button
              variant="ghost"
              size="icon"
              aria-label="Expand sidebar"
              onClick={() => setCollapsed(false)}
            >
              <SidebarToggleIcon collapsed />
            </Button>
          </div>
        ) : null}

        {renderNavGroups(!collapsed)}

        <div className="jp-sidebar__footer" style={collapsed ? { justifyContent: 'center' } : undefined}>
          <Avatar initials={userInitials} label={userName} />
          {!collapsed ? (
            <div style={{ minWidth: 0, display: 'flex', flexDirection: 'column' }}>
              <span style={{ fontSize: 'var(--text-support)', fontWeight: 500, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {userName}
              </span>
              <span style={{ fontSize: '0.6875rem', color: 'var(--text-muted)' }}>
                {userSubtitle}
              </span>
            </div>
          ) : null}
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileOpen ? (
        <>
          <div className="jp-drawer-backdrop" onClick={() => setMobileOpen(false)} />
          <div className="jp-drawer" role="dialog" aria-modal="true" aria-label="Navigation menu">
            <div className="jp-row-between" style={{ marginBottom: 20 }}>
              <div className="jp-brand-lockup">
                <JobPilotMark size={30} />
                <span className="jp-brand-name">JobPilot AI</span>
              </div>
              <Button variant="ghost" size="icon" aria-label="Close menu" onClick={() => setMobileOpen(false)}>
                <CloseIcon size={18} />
              </Button>
            </div>
            {renderNavGroups(true, () => setMobileOpen(false))}
          </div>
        </>
      ) : null}

      {/* Main Column */}
      <div className="jp-main" data-collapsed={collapsed}>
        <header className="jp-topbar">
          <div className="jp-topbar__left">
            <Button
              variant="ghost"
              size="icon"
              className="jp-mobile-menu-btn"
              aria-label="Open navigation menu"
              onClick={() => setMobileOpen(true)}
            >
              <MenuIcon size={19} />
            </Button>
            <h1 className="jp-topbar__title">{activeItem.label}</h1>
          </div>

          <div className="jp-topbar__right">
            <button type="button" className="jp-cmd-trigger" onClick={onOpenCommand} aria-label="Open command palette">
              <SearchIcon size={14} />
              <span className="jp-cmd-trigger__text">Search jobs, companies…</span>
              <span className="jp-kbd">Ctrl K</span>
            </button>

            <NotificationBellDropdown
              onViewAll={() => onSelectRoute('notifications')}
              onOpenPreferences={() => onSelectRoute('notifications')}
            />

            <Dropdown
              label="Account menu"
              trigger={
                <Button variant="ghost" size="icon" aria-label="Open profile menu">
                  <Avatar initials={userInitials} label={userName} />
                </Button>
              }
              items={[
                { id: 'overview', label: 'Workspace', onSelect: () => onSelectRoute('overview') },
                { id: 'prefs', label: 'Settings', onSelect: () => onNotify('Settings UI will be available in the next update.') },
                { id: 'signout', label: 'Sign Out', danger: true, onSelect: onSignOut },
              ]}
            />
          </div>
        </header>

        <main id="main-content" className="jp-content">
          {children}
        </main>
      </div>

      {/* Floating Mobile Bottom Navigation */}
      <nav className="jp-mobile-nav" aria-label="Quick navigation">
        {MOBILE_DESTINATIONS.map((id) => {
          const item = NAV_ITEMS.find((n) => n.id === id)!;
          return (
            <button
              key={id}
              type="button"
              className="jp-mobile-nav__item"
              data-active={activeRoute === id}
              aria-current={activeRoute === id ? 'page' : undefined}
              onClick={() => onSelectRoute(id)}
            >
              <NavIcon id={id} size={18} />
              <span>{item.label.split(' ')[0]}</span>
            </button>
          );
        })}
      </nav>
    </div>
  );
}
