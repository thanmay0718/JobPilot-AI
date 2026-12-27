import type { CSSProperties, ReactNode } from 'react';
import type { NavRouteId } from '../../types/navigation';

interface IconProps {
  size?: number;
  className?: string;
  style?: CSSProperties;
}

function Svg({ size = 18, className, style, children }: IconProps & { children: ReactNode }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.6}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className={className}
      style={style}
    >
      {children}
    </svg>
  );
}

/**
 * Original JobPilot AI geometric brand symbol:
 * A precision forward-navigation wing inside a dark layered squircle tile.
 */
export function JobPilotMark({ size = 32 }: { size?: number }) {
  return (
    <span
      aria-hidden="true"
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        width: size,
        height: size,
        borderRadius: Math.round(size * 0.28),
        background: 'linear-gradient(145deg, #252529 0%, #0e0e10 100%)',
        border: '1px solid rgba(255,255,255,0.16)',
        boxShadow: '0 2px 10px rgba(0,0,0,0.6), inset 0 1px 0 rgba(255,255,255,0.18)',
        flexShrink: 0,
      }}
    >
      <svg width={Math.round(size * 0.58)} height={Math.round(size * 0.58)} viewBox="0 0 24 24" fill="none">
        <path
          d="M4 19.5L12 3.5L20 19.5L12 15.2L4 19.5Z"
          fill="url(#jp-mark-grad)"
          stroke="rgba(255,255,255,0.35)"
          strokeWidth="0.9"
          strokeLinejoin="round"
        />
        <path d="M12 3.5V15.2" stroke="rgba(255,255,255,0.55)" strokeWidth="0.9" />
        <defs>
          <linearGradient id="jp-mark-grad" x1="4" y1="3.5" x2="20" y2="19.5" gradientUnits="userSpaceOnUse">
            <stop stopColor="#FFFFFF" />
            <stop offset="0.65" stopColor="#8EC5FF" />
            <stop offset="1" stopColor="#0A84FF" />
          </linearGradient>
        </defs>
      </svg>
    </span>
  );
}

export function NavIcon({ id, size = 18 }: { id: NavRouteId; size?: number }) {
  switch (id) {
    case 'overview':
      return (
        <Svg size={size}>
          <rect x="3" y="3" width="7" height="7" rx="1.8" />
          <rect x="14" y="3" width="7" height="7" rx="1.8" />
          <rect x="3" y="14" width="7" height="7" rx="1.8" />
          <rect x="14" y="14" width="7" height="7" rx="1.8" />
        </Svg>
      );
    case 'discover':
      return (
        <Svg size={size}>
          <circle cx="11" cy="11" r="7" />
          <path d="M20 20l-3.5-3.5" />
        </Svg>
      );
    case 'recommended':
      return (
        <Svg size={size}>
          <path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z" />
        </Svg>
      );
    case 'saved':
      return (
        <Svg size={size}>
          <path d="M6 4h12a1 1 0 011 1v15l-7-4-7 4V5a1 1 0 011-1z" />
        </Svg>
      );
    case 'applications':
      return (
        <Svg size={size}>
          <rect x="3" y="6" width="18" height="14" rx="2" />
          <path d="M8 6V4.5A1.5 1.5 0 019.5 3h5A1.5 1.5 0 0116 4.5V6" />
          <path d="M3 12h18" />
        </Svg>
      );
    case 'interviews':
      return (
        <Svg size={size}>
          <rect x="3" y="5" width="18" height="16" rx="2" />
          <path d="M16 3v4M8 3v4M3 10h18" />
        </Svg>
      );
    case 'resumes':
      return (
        <Svg size={size}>
          <path d="M14 3H7a2 2 0 00-2 2v14a2 2 0 002 2h10a2 2 0 002-2V8l-5-5z" />
          <path d="M14 3v5h5M9 13h6M9 17h4" />
        </Svg>
      );
    case 'analytics':
      return (
        <Svg size={size}>
          <path d="M4 19h16M7 15v-4M12 15V7M17 15v-6" />
        </Svg>
      );
    case 'companies':
      return (
        <Svg size={size}>
          <path d="M4 21V5a2 2 0 012-2h7a2 2 0 012 2v16M15 9h3a2 2 0 012 2v10M2 21h20" />
          <path d="M8 7h3M8 11h3M8 15h3" />
        </Svg>
      );
    case 'notifications':
      return (
        <Svg size={size}>
          <path d="M18 8A6 6 0 006 8c0 7-3 7-3 9h18c0-2-3-2-3-9zM13.7 20a2 2 0 01-3.4 0" />
        </Svg>
      );
    case 'settings':
      return (
        <Svg size={size}>
          <circle cx="12" cy="12" r="3" />
          <path d="M12 2.5v2.2M12 19.3v2.2M4.9 4.9l1.6 1.6M17.5 17.5l1.6 1.6M2.5 12h2.2M19.3 12h2.2M4.9 19.1l1.6-1.6M17.5 6.5l1.6-1.6" />
        </Svg>
      );
  }
}

export function SearchIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <circle cx="11" cy="11" r="7" />
      <path d="M20 20l-3.5-3.5" />
    </Svg>
  );
}

export function MenuIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <path d="M4 7h16M4 12h16M4 17h16" />
    </Svg>
  );
}

export function CloseIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <path d="M6 6l12 12M18 6L6 18" />
    </Svg>
  );
}

export function SidebarToggleIcon({ collapsed }: { collapsed: boolean }) {
  return (
    <Svg size={16}>
      <rect x="3" y="4" width="18" height="16" rx="2" />
      <path d="M9 4v16" />
      {collapsed ? <path d="M13 10l2 2-2 2" /> : <path d="M15 10l-2 2 2 2" />}
    </Svg>
  );
}

export function MoreIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <circle cx="12" cy="5" r="1.2" fill="currentColor" stroke="none" />
      <circle cx="12" cy="12" r="1.2" fill="currentColor" stroke="none" />
      <circle cx="12" cy="19" r="1.2" fill="currentColor" stroke="none" />
    </Svg>
  );
}

export function ArrowUpRightIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <path d="M7 17L17 7M9 7h8v8" />
    </Svg>
  );
}

export function BellIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <path d="M18 8A6 6 0 006 8c0 7-3 7-3 9h18c0-2-3-2-3-9zM13.7 20a2 2 0 01-3.4 0" />
    </Svg>
  );
}

export function UploadIcon(props: IconProps) {
  return (
    <Svg {...props}>
      <path d="M12 16V4M7 9l5-5 5 5M4 17v2a2 2 0 002 2h12a2 2 0 002-2v-2" />
    </Svg>
  );
}
