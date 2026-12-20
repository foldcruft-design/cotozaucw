import React, { useEffect, useRef, useState } from 'react';
import { KOTO_SPRITES, MASCOT_STATES, type MascotStateId } from '../data/kotoConfig';

interface KotoMascotStageProps {
  state: MascotStateId;
  isSpeaking?: boolean;
  size?: number;
  opacity?: number;
  facingLeft?: boolean;
  agentProgress?: number | null;
  onTap: () => void;
  onPet: () => void;
  onContextMenu?: (e: React.MouseEvent) => void;
  interactive?: boolean;
  showStudioGlow?: boolean;
}

/**
 * Pure sprite-only mascot renderer matching KotoMascotEngine.kt / MascotRenderer.kt.
 * Zero artificial eyes, mouths, or rectangles drawn over Koto's artwork.
 * Uses strictly uniform proportional scaling (scaleX === scaleY) from the paw pivot.
 */
export const KotoMascotStage: React.FC<KotoMascotStageProps> = ({
  state,
  isSpeaking = false,
  size = 300,
  opacity = 1,
  facingLeft = false,
  agentProgress = null,
  onTap,
  onPet,
  onContextMenu,
  interactive = true,
  showStudioGlow = true,
}) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const [idlePose, setIdlePose] = useState<'front' | 'three_quarter' | 'three_quarter_left'>('front');
  const [gazeX, setGazeX] = useState(0);
  const [petActive, setPetActive] = useState(false);
  const lastPetRef = useRef(0);
  const petTimerRef = useRef<number | null>(null);

  // Subtle autonomous look-around when resting calmly
  useEffect(() => {
    if (state !== 'idle') return;
    let mounted = true;
    const schedule = () => {
      const wait = 3400 + Math.random() * 3200;
      return window.setTimeout(() => {
        if (!mounted) return;
        const r = Math.random();
        setIdlePose(r < 0.25 ? 'three_quarter' : r < 0.5 ? 'three_quarter_left' : 'front');
        timerId = schedule();
      }, wait);
    };
    let timerId = schedule();
    return () => {
      mounted = false;
      window.clearTimeout(timerId);
    };
  }, [state]);

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!interactive || !containerRef.current) return;
    const rect = containerRef.current.getBoundingClientRect();
    const nx = ((e.clientX - rect.left) / rect.width - 0.5) * 2;
    setGazeX(Math.max(-1, Math.min(1, nx)));

    if (e.buttons === 1) {
      const now = Date.now();
      if (now - lastPetRef.current > 420) {
        lastPetRef.current = now;
        setPetActive(true);
        onPet();
        if (petTimerRef.current) window.clearTimeout(petTimerRef.current);
        petTimerRef.current = window.setTimeout(() => setPetActive(false), 1100);
      }
    }
  };

  const meta = MASCOT_STATES.find((s) => s.id === state) ?? MASCOT_STATES[0];

  let poseKey = meta.pose;
  if (state === 'idle') {
    poseKey = idlePose;
  } else if (state === 'walk') {
    poseKey = facingLeft ? 'side_left' : 'side_right';
  } else if (state === 'curious' || state === 'gaze') {
    if (gazeX > 0.3) poseKey = 'three_quarter';
    else if (gazeX < -0.3) poseKey = 'three_quarter_left';
  }

  const spriteSrc = KOTO_SPRITES[poseKey];

  const animClass = isSpeaking
    ? 'anim-speak'
    : state === 'sleep'
      ? 'anim-sleep'
      : state === 'joy'
        ? 'anim-joy'
        : state === 'purr' || petActive
          ? 'anim-purr'
          : state === 'ear_wiggle'
            ? 'anim-ear'
            : state === 'walk'
              ? 'anim-walk'
              : state === 'stretch'
                ? 'anim-stretch'
                : 'anim-breathe';

  const extraTransform = (() => {
    const tilt =
      state === 'head_tilt'
        ? 4.0
        : state === 'confused'
          ? -4.2
          : state === 'thinking'
            ? 2.4
            : state === 'gaze'
              ? gazeX * 3.5
              : 0;
    const scale =
      state === 'surprise' || state === 'tap'
        ? 1.04
        : state === 'sad'
          ? 0.97
          : 1;
    const ty = state === 'surprise' || state === 'tap' ? -6 : 0;
    return `translate3d(0px, ${ty}px, 0) rotate(${tilt}deg) scale(${scale})`;
  })();

  const radius = 46;
  const circumference = 2 * Math.PI * radius;
  const showProgress = agentProgress !== null && agentProgress >= 0 && agentProgress <= 1;

  return (
    <div
      ref={containerRef}
      role="button"
      tabIndex={0}
      aria-label={`Koto — ${meta.label}`}
      onClick={onTap}
      onContextMenu={onContextMenu}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onTap();
        }
      }}
      onPointerMove={handlePointerMove}
      onPointerLeave={() => setGazeX(0)}
      style={{
        width: size,
        height: size,
        opacity: state === 'sleep' ? opacity * 0.88 : opacity,
      }}
      className="relative select-none cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#66744e]/60 rounded-full flex items-center justify-center touch-none transition-opacity duration-300"
    >
      {/* Natural soft studio light backdrop (no heavy border box) */}
      {showStudioGlow && (
        <div
          aria-hidden="true"
          className="pointer-events-none absolute -inset-4 rounded-full bg-[radial-gradient(circle,rgba(155,170,130,0.16)_0%,rgba(255,255,255,0.0)_68%)] dark:bg-[radial-gradient(circle,rgba(155,170,130,0.12)_0%,rgba(0,0,0,0.0)_68%)]"
        />
      )}

      {/* Subtle ground contact shadow */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute bottom-[6%] left-1/2 -translate-x-1/2 w-[56%] h-[7%] rounded-full bg-black/14 dark:bg-black/48 blur-[7px]"
      />

      {/* Optional outer agent progress ring (never overlaps Koto's face) */}
      {showProgress && (
        <svg
          viewBox="0 0 100 100"
          className="pointer-events-none absolute inset-0 w-full h-full -rotate-90"
          aria-hidden="true"
        >
          <circle
            cx="50"
            cy="50"
            r={radius}
            fill="none"
            stroke="currentColor"
            strokeOpacity="0.14"
            strokeWidth="1.6"
            className="text-neutral-600 dark:text-neutral-300"
          />
          <circle
            cx="50"
            cy="50"
            r={radius}
            fill="none"
            stroke="#7b8a60"
            strokeWidth="2"
            strokeLinecap="round"
            strokeDasharray={circumference}
            strokeDashoffset={circumference * (1 - Math.max(0.04, agentProgress))}
            className="transition-[stroke-dashoffset] duration-300"
          />
        </svg>
      )}

      {/* Crisp original sprite only */}
      <div
        className="relative w-full h-full transition-transform duration-200 ease-out will-change-transform"
        style={{ transform: extraTransform, transformOrigin: '50% 92%' }}
      >
        <div className={`relative w-full h-full ${animClass} will-change-transform`}>
          <img
            src={spriteSrc}
            alt={`Koto — ${meta.label}`}
            draggable={false}
            referrerPolicy="no-referrer"
            className="w-full h-full object-contain pointer-events-none transition-opacity duration-150"
          />
        </div>
      </div>
    </div>
  );
};
