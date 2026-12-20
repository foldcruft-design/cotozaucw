import React, { useEffect, useRef, useState } from 'react';
import { KOTO_SPRITES, MASCOT_STATES, type MascotStateId } from '../data/kotoConfig';

interface KotoMascotStageProps {
  state: MascotStateId;
  isSpeaking?: boolean;
  size?: number;
  opacity?: number;
  onTap: () => void;
  onPet: () => void;
  interactive?: boolean;
}

export const KotoMascotStage: React.FC<KotoMascotStageProps> = ({
  state,
  isSpeaking = false,
  size = 290,
  opacity = 1,
  onTap,
  onPet,
  interactive = true,
}) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const [blink, setBlink] = useState(false);
  const [gaze, setGaze] = useState({ x: 0, y: 0 });
  const [walkFlip, setWalkFlip] = useState(false);
  const [petActive, setPetActive] = useState(false);
  const lastPetRef = useRef(0);
  const petTimerRef = useRef<number | null>(null);

  useEffect(() => {
    let mounted = true;
    let timer: number;
    const schedule = () => {
      if (!mounted) return;
      if (state === 'sleep' || state === 'purr') {
        setBlink(true);
        return;
      }
      if (state === 'blink') {
        setBlink(true);
        timer = window.setTimeout(() => {
          setBlink(false);
          timer = window.setTimeout(schedule, 650);
        }, 180);
        return;
      }
      setBlink(false);
      const wait = 2600 + Math.random() * 3400;
      timer = window.setTimeout(() => {
        if (!mounted) return;
        setBlink(true);
        timer = window.setTimeout(() => {
          setBlink(false);
          schedule();
        }, 145);
      }, wait);
    };
    schedule();
    return () => {
      mounted = false;
      window.clearTimeout(timer);
    };
  }, [state]);

  useEffect(() => {
    if (state !== 'walk') {
      setWalkFlip(false);
      return;
    }
    const id = window.setInterval(() => setWalkFlip((f) => !f), 1150);
    return () => window.clearInterval(id);
  }, [state]);

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!interactive || !containerRef.current) return;
    const rect = containerRef.current.getBoundingClientRect();
    const nx = ((e.clientX - rect.left) / rect.width - 0.5) * 2;
    const ny = ((e.clientY - rect.top) / rect.height - 0.5) * 2;
    setGaze({
      x: Math.max(-1, Math.min(1, nx)),
      y: Math.max(-1, Math.min(1, ny)),
    });
    if (e.buttons === 1 || Math.abs(e.movementX) + Math.abs(e.movementY) > 6) {
      const now = Date.now();
      if (now - lastPetRef.current > 450 && e.buttons === 1) {
        lastPetRef.current = now;
        setPetActive(true);
        onPet();
        if (petTimerRef.current) window.clearTimeout(petTimerRef.current);
        petTimerRef.current = window.setTimeout(() => setPetActive(false), 1200);
      }
    }
  };

  const meta = MASCOT_STATES.find((s) => s.id === state) ?? MASCOT_STATES[0];
  let poseKey = meta.pose;
  if (state === 'walk') {
    poseKey = walkFlip ? 'side_left' : 'side_right';
  } else if (state === 'gaze' || state === 'curious') {
    if (gaze.x > 0.35) poseKey = 'three_quarter';
    else if (gaze.x < -0.35) poseKey = 'three_quarter_left';
    else if (state === 'gaze') poseKey = 'front';
  }

  const spriteSrc = KOTO_SPRITES[poseKey];
  const isFront = poseKey === 'front';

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
        ? 7
        : state === 'confused'
          ? -6.5
          : state === 'gaze'
            ? gaze.x * 7
            : 0;
    const scale =
      state === 'surprise' || state === 'tap'
        ? 1.05
        : state === 'sad'
          ? 0.96
          : 1;
    const tx = state === 'gaze' ? gaze.x * 8 : 0;
    const ty = state === 'surprise' ? -10 : state === 'tap' ? -8 : 0;
    return `translate3d(${tx}px, ${ty}px, 0) rotate(${tilt}deg) scale(${scale})`;
  })();

  const showClosedLids = isFront && (blink || state === 'sleep' || state === 'purr' || petActive);
  const showHappyArc = state === 'purr' || petActive || state === 'joy';
  const showMouth = isFront && (isSpeaking || state === 'yawn');

  return (
    <div
      ref={containerRef}
      role="button"
      tabIndex={0}
      aria-label={`Koto — ${meta.label}`}
      onClick={onTap}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onTap();
        }
      }}
      onPointerMove={handlePointerMove}
      onPointerLeave={() => setGaze({ x: 0, y: 0 })}
      style={{ width: size, height: size, opacity }}
      className="relative select-none cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#7b8862] rounded-3xl flex items-center justify-center touch-none"
    >
      {/* Ground contact shadow */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute bottom-[4%] left-1/2 -translate-x-1/2 w-[58%] h-[6%] rounded-full bg-black/15 dark:bg-black/45 blur-[6px]"
      />

      {/* Soft olive halo ring only when petting / purring */}
      {(state === 'purr' || petActive) && (
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-4 rounded-full border border-[#8e9b75]/45 transition-opacity duration-200"
        />
      )}

      <div
        className="relative w-full h-full transition-transform duration-200 ease-out will-change-transform"
        style={{ transform: extraTransform }}
      >
        <div className={`relative w-full h-full ${animClass} will-change-transform`}>
          <img
            src={spriteSrc}
            alt={`Koto — ${meta.label}`}
            draggable={false}
            referrerPolicy="no-referrer"
            className="w-full h-full object-contain pointer-events-none"
          />

          {/* Fur-matched SVG eyelids & subtle mouth sync aligned to koto_front.png (512x512) */}
          {(showClosedLids || showMouth) && (
            <svg
              viewBox="0 0 512 512"
              className="pointer-events-none absolute inset-0 w-full h-full"
              aria-hidden="true"
            >
              {showClosedLids && (
                <>
                  {/* Left eye measured center: (204, 196) */}
                  <rect x="171" y="168" width="66" height="56" rx="26" fill="#B0A9AE" />
                  <path
                    d={
                      showHappyArc
                        ? 'M 178 201 Q 204 176 230 201'
                        : 'M 178 194 Q 204 212 230 194'
                    }
                    stroke="#28262A"
                    strokeWidth="6"
                    strokeLinecap="round"
                    fill="none"
                  />
                  {/* Right eye measured center: (315, 189) */}
                  <rect x="283" y="162" width="64" height="54" rx="25" fill="#BEB9BC" />
                  <path
                    d={
                      showHappyArc
                        ? 'M 290 194 Q 315 170 340 194'
                        : 'M 290 187 Q 315 204 340 187'
                    }
                    stroke="#28262A"
                    strokeWidth="6"
                    strokeLinecap="round"
                    fill="none"
                  />
                </>
              )}
              {showMouth && (
                <ellipse
                  cx="258"
                  cy="262"
                  rx={state === 'yawn' ? 14 : 9}
                  ry={state === 'yawn' ? 18 : 7}
                  fill="#453638"
                  opacity="0.88"
                />
              )}
            </svg>
          )}
        </div>
      </div>
    </div>
  );
};
