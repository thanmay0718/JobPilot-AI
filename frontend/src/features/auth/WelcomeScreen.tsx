import { useCallback, useRef, type PointerEvent } from 'react';
import { Button } from '../../components/ui/Button';
import { JobPilotMark } from '../../components/ui/Icons';
import { FlowLayout } from './FlowLayout';

export function WelcomeScreen({
  onGetStarted,
  onSignIn,
}: {
  onGetStarted: () => void;
  onSignIn: () => void;
}) {
  const stageRef = useRef<HTMLDivElement | null>(null);

  const handleMove = useCallback((e: PointerEvent<HTMLDivElement>) => {
    if (e.pointerType === 'touch') return;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const el = stageRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();
    const rx = ((rect.top + rect.height / 2 - e.clientY) / rect.height) * 14;
    const ry = ((e.clientX - (rect.left + rect.width / 2)) / rect.width) * 14;
    el.style.transform = `rotateX(${rx.toFixed(2)}deg) rotateY(${ry.toFixed(2)}deg)`;
  }, []);

  const handleLeave = useCallback(() => {
    if (stageRef.current) stageRef.current.style.transform = '';
  }, []);

  return (
    <FlowLayout
      rightSlot={
        <Button variant="ghost" size="sm" onClick={onSignIn}>
          Sign in
        </Button>
      }
    >
      <div className="jp-welcome jp-reveal" onPointerMove={handleMove} onPointerLeave={handleLeave}>
        <div>
          <h1 className="jp-welcome__title">
            Your next opportunity.
            <br />
            <span style={{ color: 'var(--text-secondary)' }}>Made personal.</span>
          </h1>
          <p className="jp-welcome__sub">
            Discover relevant openings, understand your resume match, and manage your applications in one calm, focused workspace.
          </p>
          <div className="jp-row" style={{ marginTop: 36 }}>
            <Button variant="primary" size="lg" onClick={onGetStarted}>
              Get started
            </Button>
            <Button variant="secondary" size="lg" onClick={onSignIn}>
              Sign in
            </Button>
          </div>
          <p style={{ marginTop: 20, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
            Nothing is ever submitted without your explicit approval.
          </p>
        </div>

        <div className="jp-hero-stage" aria-hidden="true">
          <div ref={stageRef} className="jp-orbital">
            <div className="jp-orbital__ring jp-orbital__ring--1" />
            <div className="jp-orbital__ring jp-orbital__ring--2" />
            <div className="jp-orbital__core">
              <JobPilotMark size={64} />
            </div>
          </div>
        </div>
      </div>
    </FlowLayout>
  );
}
