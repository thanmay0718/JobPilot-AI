import { useCallback, useRef, type PointerEvent, type ReactNode } from 'react';

export interface TiltCardProps {
  children: ReactNode;
  className?: string;
  maxTiltDeg?: number;
  elevated?: boolean;
}

/**
 * Selective dimensional surface with subtle 2.5-3.5 degree pointer-responsive
 * perspective tilt and cursor-following edge highlight. Automatically disabled
 * on touch devices and when prefers-reduced-motion is enabled.
 */
export function TiltCard({
  children,
  className = '',
  maxTiltDeg = 3,
  elevated = false,
}: TiltCardProps) {
  const ref = useRef<HTMLDivElement | null>(null);

  const handleMove = useCallback(
    (e: PointerEvent<HTMLDivElement>) => {
      if (e.pointerType === 'touch') return;
      if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      const el = ref.current;
      if (!el) return;
      const rect = el.getBoundingClientRect();
      const px = (e.clientX - rect.left) / rect.width;
      const py = (e.clientY - rect.top) / rect.height;
      const rotateY = (px - 0.5) * 2 * maxTiltDeg;
      const rotateX = (0.5 - py) * 2 * maxTiltDeg;
      el.style.transform = `perspective(900px) rotateX(${rotateX.toFixed(2)}deg) rotateY(${rotateY.toFixed(2)}deg) translate3d(0, -2px, 0)`;
      el.style.setProperty('--glare-x', `${(px * 100).toFixed(1)}%`);
      el.style.setProperty('--glare-y', `${(py * 100).toFixed(1)}%`);
    },
    [maxTiltDeg]
  );

  const handleLeave = useCallback(() => {
    const el = ref.current;
    if (!el) return;
    el.style.transform = '';
  }, []);

  return (
    <div
      ref={ref}
      onPointerMove={handleMove}
      onPointerLeave={handleLeave}
      className={`jp-card jp-card--interactive jp-tilt-card ${elevated ? 'jp-card--elevated' : ''} ${className}`}
    >
      <div className="jp-tilt-card__glare" aria-hidden="true" />
      {children}
    </div>
  );
}
