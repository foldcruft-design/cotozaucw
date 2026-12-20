import React, { useEffect, useRef, useState } from 'react';
import {
  Check,
  Maximize2,
  Mic,
  MicOff,
  Minus,
  Moon,
  MoveHorizontal,
  Plus,
  Send,
  Sun,
  X,
  Undo2,
  EyeOff,
  Square,
} from 'lucide-react';
import { KotoMascotStage } from './KotoMascotStage';
import type { MascotStateId } from '../data/kotoConfig';

export interface AgentStepPreview {
  id: string;
  title: string;
  toolName: string;
  status: 'pending' | 'running' | 'confirm' | 'done' | 'failed';
  requiresConfirmation?: boolean;
}

export interface OverlayChatMsg {
  id: string;
  role: 'user' | 'assistant';
  text: string;
}

interface DesktopPetOverlayProps {
  visible: boolean;
  mascotState: MascotStateId;
  autonomousWalk: boolean;
  isSpeaking: boolean;
  isListening: boolean;
  messages: OverlayChatMsg[];
  chatInput: string;
  chatBusy: boolean;
  agentSteps: AgentStepPreview[];
  agentProgress: number | null;
  onChatInputChange: (val: string) => void;
  onSend: () => void;
  onToggleListen: () => void;
  onSetMascotState: (next: MascotStateId, durationMs?: number) => void;
  onApproveStep: () => void;
  onDeclineStep: () => void;
  onStopAgent: () => void;
  onUndoLast?: () => void;
  onStopOverlay: () => void;
}

export const DesktopPetOverlay: React.FC<DesktopPetOverlayProps> = ({
  visible,
  mascotState,
  autonomousWalk,
  isSpeaking,
  isListening,
  messages,
  chatInput,
  chatBusy,
  agentSteps,
  agentProgress,
  onChatInputChange,
  onSend,
  onToggleListen,
  onSetMascotState,
  onApproveStep,
  onDeclineStep,
  onStopAgent,
  onUndoLast,
  onStopOverlay,
}) => {
  const [size, setSize] = useState(118);
  const [pos, setPos] = useState({ x: 32, y: 180 });
  const [facingLeft, setFacingLeft] = useState(false);
  const [chatOpen, setChatOpen] = useState(false);
  const [chatMinimized, setChatMinimized] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [hiddenUntil, setHiddenUntil] = useState<number | null>(null);

  const dragRef = useRef<{ startX: number; startY: number; origX: number; origY: number; moved: boolean; active: boolean }>({
    startX: 0,
    startY: 0,
    origX: 0,
    origY: 0,
    moved: false,
    active: false,
  });
  const longPressTimerRef = useRef<number | null>(null);
  const targetRef = useRef<{ x: number; y: number } | null>(null);
  const lastTouchRef = useRef(Date.now());
  const msgsEndRef = useRef<HTMLDivElement>(null);

  // Clamp initial position on mount / resize
  useEffect(() => {
    const clamp = () => {
      setPos((prev) => ({
        x: Math.max(12, Math.min(window.innerWidth - size - 12, prev.x)),
        y: Math.max(76, Math.min(window.innerHeight - size - 20, prev.y)),
      }));
    };
    clamp();
    window.addEventListener('resize', clamp);
    return () => window.removeEventListener('resize', clamp);
  }, [size]);

  // Reset hidden timer when overlay restarts
  useEffect(() => {
    if (visible) setHiddenUntil(null);
  }, [visible]);

  useEffect(() => {
    if (!hiddenUntil) return;
    const ms = Math.max(0, hiddenUntil - Date.now());
    const id = window.setTimeout(() => setHiddenUntil(null), ms);
    return () => window.clearTimeout(id);
  }, [hiddenUntil]);

  // Auto-scroll compact chat window
  useEffect(() => {
    if (chatOpen && !chatMinimized) {
      msgsEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages, agentSteps, chatOpen, chatMinimized]);

  // Autonomous locomotion loop matching MovementController.kt
  useEffect(() => {
    if (!visible || !autonomousWalk || hiddenUntil) return;
    let rafId = 0;
    let lastTs = performance.now();

    const loop = (ts: number) => {
      const dt = Math.min(0.05, (ts - lastTs) / 1000);
      lastTs = ts;

      const blocked =
        dragRef.current.active ||
        chatOpen ||
        menuOpen ||
        mascotState === 'sleep' ||
        mascotState === 'thinking' ||
        mascotState === 'ear_wiggle' ||
        mascotState === 'purr';

      if (!blocked && Date.now() - lastTouchRef.current > 2400) {
        setPos((prev) => {
          const maxX = Math.max(16, window.innerWidth - size - 16);
          const minY = Math.round(window.innerHeight * 0.14);
          const maxY = Math.max(minY + 16, window.innerHeight - size - Math.round(window.innerHeight * 0.12));

          if (!targetRef.current) {
            if (Math.random() < dt * 0.25) {
              const tx = 16 + Math.random() * (maxX - 16);
              const ty = minY + Math.random() * (maxY - minY);
              targetRef.current = { x: tx, y: ty };
              setFacingLeft(tx < prev.x);
              onSetMascotState('walk');
            }
            return prev;
          }

          const dx = targetRef.current.x - prev.x;
          const dy = targetRef.current.y - prev.y;
          const dist = Math.hypot(dx, dy);
          if (dist < 6) {
            targetRef.current = null;
            onSetMascotState('idle');
            return prev;
          }
          const speed = 56;
          const step = Math.min(dist, speed * dt);
          const nx = Math.max(16, Math.min(maxX, prev.x + (dx / dist) * step));
          const ny = Math.max(minY, Math.min(maxY, prev.y + (dy / dist) * step));
          return { x: nx, y: ny };
        });
      }

      rafId = requestAnimationFrame(loop);
    };

    rafId = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(rafId);
  }, [visible, autonomousWalk, hiddenUntil, chatOpen, menuOpen, mascotState, size, onSetMascotState]);

  if (!visible || (hiddenUntil && Date.now() < hiddenUntil)) {
    return null;
  }

  const clearLongPress = () => {
    if (longPressTimerRef.current) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.button === 2) return;
    lastTouchRef.current = Date.now();
    targetRef.current = null;
    dragRef.current = {
      startX: e.clientX,
      startY: e.clientY,
      origX: pos.x,
      origY: pos.y,
      moved: false,
      active: true,
    };
    e.currentTarget.setPointerCapture(e.pointerId);

    clearLongPress();
    longPressTimerRef.current = window.setTimeout(() => {
      if (!dragRef.current.moved) {
        setMenuOpen(true);
        setChatOpen(false);
        dragRef.current.active = false;
      }
    }, 520);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!dragRef.current.active) return;
    const dx = e.clientX - dragRef.current.startX;
    const dy = e.clientY - dragRef.current.startY;
    if (Math.hypot(dx, dy) > 8) {
      dragRef.current.moved = true;
      clearLongPress();
      setMenuOpen(false);
    }
    if (dragRef.current.moved) {
      setFacingLeft(dx < 0);
      setPos({
        x: Math.max(8, Math.min(window.innerWidth - size - 8, dragRef.current.origX + dx)),
        y: Math.max(68, Math.min(window.innerHeight - size - 8, dragRef.current.origY + dy)),
      });
    }
  };

  const handlePointerUp = () => {
    clearLongPress();
    const wasMoved = dragRef.current.moved;
    dragRef.current.active = false;
    lastTouchRef.current = Date.now();
    if (!wasMoved && !menuOpen) {
      if (mascotState === 'sleep') {
        onSetMascotState('wake', 1100);
      }
      setChatOpen((v) => !v);
      setChatMinimized(false);
    }
  };

  const snapToNearestEdge = () => {
    const destX = pos.x + size / 2 < window.innerWidth / 2 ? 16 : Math.max(16, window.innerWidth - size - 16);
    setPos((p) => ({ ...p, x: destX }));
    targetRef.current = null;
    setMenuOpen(false);
  };

  // Place compact chat window smartly beside Koto without leaving viewport
  const chatWidth = Math.min(340, window.innerWidth - 28);
  const placeLeft = pos.x + size + 14 + chatWidth > window.innerWidth;
  const chatLeft = placeLeft
    ? Math.max(12, pos.x - chatWidth - 12)
    : Math.min(window.innerWidth - chatWidth - 12, pos.x + size + 12);
  const chatTop = Math.max(76, Math.min(window.innerHeight - (chatMinimized ? 72 : 390), pos.y - 40));

  const menuLeft = Math.max(12, Math.min(window.innerWidth - 220, pos.x));
  const menuTop = Math.max(76, Math.min(window.innerHeight - 280, pos.y + size + 8));

  return (
    <div className="fixed inset-0 z-40 pointer-events-none" aria-label="Экранный питомец Koto">
      {/* Transparent mascot hit area only — outside clicks pass right through */}
      <div
        className="pointer-events-auto fixed touch-none"
        style={{ left: pos.x, top: pos.y, width: size, height: size }}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onContextMenu={(e) => {
          e.preventDefault();
          setMenuOpen(true);
          setChatOpen(false);
        }}
      >
        <KotoMascotStage
          state={mascotState}
          isSpeaking={isSpeaking}
          size={size}
          facingLeft={facingLeft}
          agentProgress={agentProgress}
          showStudioGlow={false}
          onTap={() => {}}
          onPet={() => {
            lastTouchRef.current = Date.now();
            onSetMascotState('purr', 1400);
          }}
        />
      </div>

      {/* Long-press / Right-click context menu */}
      {menuOpen && (
        <div
          className="pointer-events-auto fixed glass-dock rounded-2xl p-1.5 w-52 space-y-0.5 text-sm text-neutral-900 dark:text-neutral-100"
          style={{ left: menuLeft, top: menuTop }}
        >
          <button
            onClick={() => {
              onSetMascotState(mascotState === 'sleep' ? 'wake' : 'sleep', mascotState === 'sleep' ? 1200 : undefined);
              setMenuOpen(false);
            }}
            className="w-full px-3 py-2 rounded-xl flex items-center gap-2.5 text-xs font-medium hover:bg-black/6 dark:hover:bg-white/8 cursor-pointer"
          >
            {mascotState === 'sleep' ? <Sun className="w-3.5 h-3.5" /> : <Moon className="w-3.5 h-3.5" />}
            {mascotState === 'sleep' ? 'Разбудить Koto' : 'Уложить спать'}
          </button>
          <button
            onClick={snapToNearestEdge}
            className="w-full px-3 py-2 rounded-xl flex items-center gap-2.5 text-xs font-medium hover:bg-black/6 dark:hover:bg-white/8 cursor-pointer"
          >
            <MoveHorizontal className="w-3.5 h-3.5" />
            К ближайшему краю
          </button>
          <div className="flex items-center justify-between px-3 py-1.5 text-xs text-neutral-600 dark:text-neutral-400">
            <span>Размер</span>
            <div className="flex items-center gap-1">
              <button
                onClick={() => setSize((s) => Math.max(84, s - 16))}
                aria-label="Уменьшить"
                className="w-6 h-6 rounded-lg bg-black/6 dark:bg-white/10 flex items-center justify-center cursor-pointer"
              >
                <Minus className="w-3 h-3" />
              </button>
              <span className="tabular-nums w-8 text-center">{size}</span>
              <button
                onClick={() => setSize((s) => Math.min(180, s + 16))}
                aria-label="Увеличить"
                className="w-6 h-6 rounded-lg bg-black/6 dark:bg-white/10 flex items-center justify-center cursor-pointer"
              >
                <Plus className="w-3 h-3" />
              </button>
            </div>
          </div>
          <button
            onClick={() => {
              setHiddenUntil(Date.now() + 5 * 60_000);
              setMenuOpen(false);
            }}
            className="w-full px-3 py-2 rounded-xl flex items-center gap-2.5 text-xs font-medium hover:bg-black/6 dark:hover:bg-white/8 cursor-pointer"
          >
            <EyeOff className="w-3.5 h-3.5" />
            Скрыть на 5 минут
          </button>
          <div className="my-1 border-t border-black/8 dark:border-white/10" />
          <button
            onClick={() => {
              setMenuOpen(false);
              onStopOverlay();
            }}
            className="w-full px-3 py-2 rounded-xl flex items-center gap-2.5 text-xs font-medium text-neutral-700 dark:text-neutral-300 hover:bg-black/6 dark:hover:bg-white/8 cursor-pointer"
          >
            <Square className="w-3.5 h-3.5" />
            Убрать с экрана
          </button>
        </div>
      )}

      {/* Compact Floating Glass Chat Window beside Koto */}
      {chatOpen && (
        <div
          className="pointer-events-auto fixed glass-dock rounded-3xl flex flex-col overflow-hidden text-neutral-900 dark:text-neutral-100"
          style={{ left: chatLeft, top: chatTop, width: chatWidth, maxHeight: chatMinimized ? 56 : 380 }}
        >
          <div className="px-3.5 py-2.5 flex items-center justify-between gap-2 border-b border-black/8 dark:border-white/10">
            <div className="flex items-center gap-2 min-w-0">
              <img src="/koto/koto_icon.png" alt="Koto" className="w-6 h-6 rounded-full shrink-0" />
              <span className="text-xs font-semibold truncate">Koto</span>
            </div>
            <div className="flex items-center gap-1 shrink-0">
              <button
                onClick={() => setChatMinimized((m) => !m)}
                aria-label={chatMinimized ? 'Развернуть' : 'Свернуть'}
                className="w-7 h-7 rounded-lg hover:bg-black/6 dark:hover:bg-white/10 flex items-center justify-center cursor-pointer"
              >
                {chatMinimized ? <Maximize2 className="w-3.5 h-3.5" /> : <Minus className="w-3.5 h-3.5" />}
              </button>
              <button
                onClick={() => setChatOpen(false)}
                aria-label="Закрыть чат"
                className="w-7 h-7 rounded-lg hover:bg-black/6 dark:hover:bg-white/10 flex items-center justify-center cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>

          {!chatMinimized && (
            <>
              <div className="flex-1 overflow-y-auto px-3.5 py-3 space-y-2.5 text-xs">
                {messages.slice(-6).map((m) => (
                  <div key={m.id} className={`flex ${m.role === 'user' ? 'justify-end' : 'justify-start'}`}>
                    <div
                      className={`max-w-[88%] rounded-2xl px-3 py-2 leading-relaxed ${
                        m.role === 'user'
                          ? 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                          : 'bg-black/[0.045] dark:bg-white/[0.07]'
                      }`}
                    >
                      {m.text}
                    </div>
                  </div>
                ))}

                {agentSteps.length > 0 && (
                  <div className="rounded-2xl p-2.5 bg-black/[0.04] dark:bg-white/[0.06] space-y-1.5">
                    <div className="flex items-center justify-between text-[11px] font-medium text-neutral-600 dark:text-neutral-300">
                      <span>План действий</span>
                      {chatBusy ? (
                        <button onClick={onStopAgent} className="underline cursor-pointer">
                          Стоп
                        </button>
                      ) : (
                        onUndoLast && (
                          <button onClick={onUndoLast} className="inline-flex items-center gap-1 underline cursor-pointer">
                            <Undo2 className="w-3 h-3" /> Отменить
                          </button>
                        )
                      )}
                    </div>
                    {agentSteps.map((s) => (
                      <div key={s.id} className="space-y-1">
                        <div className="flex items-center justify-between gap-2">
                          <span className="truncate">{s.title}</span>
                          <span className="text-[10px] opacity-65 shrink-0">
                            {s.status === 'done'
                              ? 'готово'
                              : s.status === 'running'
                                ? 'выполняется'
                                : s.status === 'confirm'
                                  ? 'нужно подтверждение'
                                  : s.status === 'failed'
                                    ? 'ошибка'
                                    : 'ожидает'}
                          </span>
                        </div>
                        {s.status === 'confirm' && (
                          <div className="flex items-center gap-1.5 pt-0.5">
                            <button
                              onClick={onApproveStep}
                              className="px-2.5 py-1 rounded-lg bg-[#66744e] text-white inline-flex items-center gap-1 cursor-pointer"
                            >
                              <Check className="w-3 h-3" /> Подтвердить
                            </button>
                            <button
                              onClick={onDeclineStep}
                              className="px-2.5 py-1 rounded-lg bg-black/8 dark:bg-white/10 cursor-pointer"
                            >
                              Пропустить
                            </button>
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                )}

                <div ref={msgsEndRef} />
              </div>

              <div className="p-2.5 border-t border-black/8 dark:border-white/10 flex items-center gap-1.5">
                <button
                  onClick={onToggleListen}
                  aria-label="Голосовой ввод"
                  className={`w-9 h-9 rounded-xl flex items-center justify-center shrink-0 cursor-pointer ${
                    isListening ? 'bg-[#66744e] text-white' : 'bg-black/5 dark:bg-white/8'
                  }`}
                >
                  {isListening ? <MicOff className="w-3.5 h-3.5" /> : <Mic className="w-3.5 h-3.5" />}
                </button>
                <input
                  value={chatInput}
                  onChange={(e) => onChatInputChange(e.target.value)}
                  onKeyDown={(e) => e.key === 'Enter' && onSend()}
                  placeholder="Напишите Koto…"
                  className="flex-1 h-9 px-3 rounded-xl text-xs bg-black/5 dark:bg-white/8 placeholder:text-neutral-500 outline-none"
                />
                <button
                  onClick={onSend}
                  disabled={chatBusy}
                  aria-label="Отправить"
                  className="w-9 h-9 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 flex items-center justify-center shrink-0 disabled:opacity-50 cursor-pointer"
                >
                  <Send className="w-3.5 h-3.5" />
                </button>
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
};
