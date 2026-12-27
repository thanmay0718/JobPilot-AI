import type { ReactNode } from 'react';
import { JobPilotMark } from '../../components/ui/Icons';

export function FlowLayout({
  rightSlot,
  onBrandClick,
  children,
}: {
  rightSlot?: ReactNode;
  onBrandClick?: () => void;
  children: ReactNode;
}) {
  return (
    <div className="jp-flow">
      <div className="jp-flow__glow" aria-hidden="true" />
      <header className="jp-flow__topbar">
        <button
          type="button"
          onClick={onBrandClick}
          className="jp-brand-lockup"
          style={{ background: 'transparent', border: 0, padding: 0, cursor: onBrandClick ? 'pointer' : 'default' }}
          aria-label="JobPilot AI home"
        >
          <JobPilotMark size={30} />
          <span className="jp-brand-name">JobPilot AI</span>
        </button>
        <div>{rightSlot}</div>
      </header>
      <main className="jp-flow__body">{children}</main>
    </div>
  );
}
