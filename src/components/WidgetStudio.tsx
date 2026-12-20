import React, { useEffect, useMemo, useState } from 'react';
import {
  Calendar,
  Check,
  CloudSun,
  Edit3,
  Gamepad2,
  Moon,
  Pause,
  Play,
  Plus,
  RotateCcw,
  Trash2,
  Wand2,
} from 'lucide-react';

export type WebWidgetTemplate =
  | 'checklist'
  | 'reminder'
  | 'schedule'
  | 'timer'
  | 'countdown'
  | 'note'
  | 'progress'
  | 'calendar'
  | 'habits'
  | 'weather';

export type WebWidgetTint =
  | 'frost_silver'
  | 'graphite'
  | 'milky_white'
  | 'slate_mist'
  | 'olive_mist';

export type WebWidgetSize = 'S' | 'M' | 'L';
export type WebWidgetLayout = 'compact' | 'expanded';
export type WebContrastMode = 'auto' | 'light' | 'dark';
export type WebProgressVisual = 'dots' | 'bars' | 'ring';

export interface WebWidgetItem {
  id: string;
  label: string;
  done: boolean;
  timeLabel?: string;
  streak?: number;
}

export interface WebWidgetSpec {
  id: string;
  title: string;
  subtitle: string;
  template: WebWidgetTemplate;
  items: WebWidgetItem[];
  noteBody: string;
  daysLeft: number;
  timerDurationSec: number;
  timerRemainingSec: number;
  timerRunning: boolean;
  progressCurrent: number;
  progressTotal: number;
  weatherCity: string;
  weatherTempC: number;
  weatherCondition: string;
  weatherHighC: number;
  weatherLowC: number;
  style: {
    opacity: number;
    tint: WebWidgetTint;
    size: WebWidgetSize;
    cornerRadius: number;
    showMascot: boolean;
    layout: WebWidgetLayout;
    contrast: WebContrastMode;
    progressVisual: WebProgressVisual;
  };
}

const TEMPLATE_META: Record<WebWidgetTemplate, { label: string; defaultTint: WebWidgetTint }> = {
  checklist: { label: 'Задачи', defaultTint: 'graphite' },
  calendar: { label: 'Календарь', defaultTint: 'milky_white' },
  countdown: { label: 'Отсчёт', defaultTint: 'slate_mist' },
  timer: { label: 'Таймер', defaultTint: 'slate_mist' },
  weather: { label: 'Погода', defaultTint: 'frost_silver' },
  habits: { label: 'Привычки', defaultTint: 'olive_mist' },
  schedule: { label: 'Расписание', defaultTint: 'frost_silver' },
  progress: { label: 'Прогресс', defaultTint: 'olive_mist' },
  reminder: { label: 'Напоминание', defaultTint: 'graphite' },
  note: { label: 'Заметка', defaultTint: 'milky_white' },
};

const TINT_OPTIONS: Array<{ id: WebWidgetTint; label: string; swatch: string }> = [
  { id: 'frost_silver', label: 'Серебро', swatch: '#dce2ea' },
  { id: 'graphite', label: 'Графит', swatch: '#20252d' },
  { id: 'milky_white', label: 'Молочный', swatch: '#f3f5f8' },
  { id: 'slate_mist', label: 'Сланец', swatch: '#394b61' },
  { id: 'olive_mist', label: 'Олива', swatch: '#5f6f4c' },
];

const INITIAL_WIDGETS: WebWidgetSpec[] = [
  {
    id: 'w-calendar',
    title: 'Календарь',
    subtitle: 'Ближайшие события',
    template: 'calendar',
    items: [
      { id: 'c1', label: 'Встреча с командой', done: false, timeLabel: '10:30' },
      { id: 'c2', label: 'Разбор макетов Koto Glass', done: false, timeLabel: '14:00' },
      { id: 'c3', label: 'Прогулка вечером', done: false, timeLabel: '19:30' },
    ],
    noteBody: '',
    daysLeft: 14,
    timerDurationSec: 1500,
    timerRemainingSec: 1500,
    timerRunning: false,
    progressCurrent: 1,
    progressTotal: 3,
    weatherCity: '',
    weatherTempC: 21,
    weatherCondition: 'Переменная облачность',
    weatherHighC: 22,
    weatherLowC: 17,
    style: {
      opacity: 0.84,
      tint: 'milky_white',
      size: 'M',
      cornerRadius: 28,
      showMascot: false,
      layout: 'expanded',
      contrast: 'light',
      progressVisual: 'bars',
    },
  },
  {
    id: 'w-tasks',
    title: 'Задачи дня',
    subtitle: 'Koto Glass',
    template: 'checklist',
    items: [
      { id: 't1', label: 'Пройти модуль по Compose', done: true },
      { id: 't2', label: 'Проверить макеты виджетов', done: true },
      { id: 't3', label: 'Подготовить заметку к релизу', done: false },
      { id: 't4', label: 'Собрать APK в GitHub Actions', done: false },
    ],
    noteBody: '',
    daysLeft: 0,
    timerDurationSec: 1500,
    timerRemainingSec: 1500,
    timerRunning: false,
    progressCurrent: 2,
    progressTotal: 4,
    weatherCity: '',
    weatherTempC: 21,
    weatherCondition: '',
    weatherHighC: 22,
    weatherLowC: 17,
    style: {
      opacity: 0.78,
      tint: 'graphite',
      size: 'M',
      cornerRadius: 26,
      showMascot: true,
      layout: 'expanded',
      contrast: 'dark',
      progressVisual: 'ring',
    },
  },
  {
    id: 'w-countdown',
    title: 'До отпуска',
    subtitle: 'Семейная поездка',
    template: 'countdown',
    items: [],
    noteBody: '',
    daysLeft: 58,
    timerDurationSec: 1500,
    timerRemainingSec: 1500,
    timerRunning: false,
    progressCurrent: 72,
    progressTotal: 100,
    weatherCity: '',
    weatherTempC: 21,
    weatherCondition: '',
    weatherHighC: 22,
    weatherLowC: 17,
    style: {
      opacity: 0.66,
      tint: 'slate_mist',
      size: 'M',
      cornerRadius: 28,
      showMascot: false,
      layout: 'expanded',
      contrast: 'dark',
      progressVisual: 'dots',
    },
  },
  {
    id: 'w-weather',
    title: 'Погода',
    subtitle: 'Москва',
    template: 'weather',
    items: [],
    noteBody: '',
    daysLeft: 0,
    timerDurationSec: 1500,
    timerRemainingSec: 1500,
    timerRunning: false,
    progressCurrent: 0,
    progressTotal: 1,
    weatherCity: 'Москва',
    weatherTempC: 21,
    weatherCondition: 'Переменная облачность',
    weatherHighC: 22,
    weatherLowC: 18,
    style: {
      opacity: 0.62,
      tint: 'frost_silver',
      size: 'S',
      cornerRadius: 30,
      showMascot: false,
      layout: 'expanded',
      contrast: 'auto',
      progressVisual: 'ring',
    },
  },
];

function resolveGlassPalette(style: WebWidgetSpec['style'], bgMode: 'dark' | 'light' | 'slate') {
  const isDarkBg = bgMode !== 'light';
  const effectiveDark =
    style.contrast === 'dark'
      ? true
      : style.contrast === 'light'
      ? false
      : style.tint === 'graphite' || style.tint === 'slate_mist'
      ? true
      : style.tint === 'milky_white'
      ? false
      : isDarkBg;

  const baseRgb: Record<WebWidgetTint, string> = {
    frost_silver: effectiveDark ? '34,38,46' : '234,238,243',
    graphite: effectiveDark ? '21,25,31' : '40,45,54',
    milky_white: effectiveDark ? '220,226,234' : '246,247,250',
    slate_mist: effectiveDark ? '30,45,66' : '216,227,240',
    olive_mist: effectiveDark ? '32,40,30' : '230,237,226',
  };

  const useLightText = effectiveDark || style.tint === 'graphite';
  return {
    bg: `rgba(${baseRgb[style.tint]}, ${style.opacity})`,
    border: useLightText ? 'rgba(255,255,255,0.24)' : 'rgba(255,255,255,0.72)',
    sheen: useLightText
      ? 'linear-gradient(150deg, rgba(255,255,255,0.16) 0%, rgba(255,255,255,0.02) 48%, rgba(0,0,0,0.08) 100%)'
      : 'linear-gradient(150deg, rgba(255,255,255,0.72) 0%, rgba(255,255,255,0.12) 45%, rgba(20,28,38,0.04) 100%)',
    text: useLightText ? '#f3f5f8' : '#15191f',
    muted: useLightText ? '#b5becb' : '#4f5a69',
    chip: useLightText ? 'rgba(255,255,255,0.14)' : 'rgba(18,24,32,0.07)',
    accent: style.tint === 'slate_mist' ? (useLightText ? '#9bb7d4' : '#3d5a76') : useLightText ? '#9baa82' : '#5e6d47',
    accentFg: useLightText ? '#121610' : '#ffffff',
    track: useLightText ? 'rgba(255,255,255,0.18)' : 'rgba(20,26,34,0.14)',
    shadow: useLightText ? '0 18px 40px rgba(0,0,0,0.34)' : '0 14px 30px rgba(24,32,42,0.14)',
  };
}

function generateLocalWidget(prompt: string): WebWidgetSpec {
  const lower = prompt.toLowerCase();
  const template: WebWidgetTemplate = lower.includes('погод')
    ? 'weather'
    : lower.includes('привыч') || lower.includes('трекер')
    ? 'habits'
    : lower.includes('расписан') || lower.includes('урок')
    ? 'schedule'
    : lower.includes('отсч') || lower.includes('дней до')
    ? 'countdown'
    : lower.includes('таймер') || lower.includes('помодоро')
    ? 'timer'
    : lower.includes('календар')
    ? 'calendar'
    : lower.includes('прогресс') || lower.includes('цел')
    ? 'progress'
    : lower.includes('напомин')
    ? 'reminder'
    : lower.includes('заметк')
    ? 'note'
    : 'checklist';

  const mins = Number(lower.match(/(\d+)\s*(?:мин|min)/)?.[1] ?? 25);
  const days = Number(lower.match(/(\d+)\s*(?:дн|day)/)?.[1] ?? 14);
  const listRaw = prompt.includes(':') ? prompt.split(':')[1] : '';
  const parsedItems = listRaw
    ? listRaw
        .split(/[,;\n]/)
        .map((s) => s.trim())
        .filter(Boolean)
        .slice(0, 6)
    : [];

  const items: WebWidgetItem[] =
    template === 'checklist' || template === 'reminder'
      ? (parsedItems.length ? parsedItems : ['Утренний план', 'Ключевая задача', 'Проверить заметки']).map((l, i) => ({
          id: `g-${i}`,
          label: l,
          done: false,
        }))
      : template === 'habits'
      ? (parsedItems.length ? parsedItems : ['Стакан воды', 'Чтение 20 минут', 'Прогулка']).map((l, i) => ({
          id: `h-${i}`,
          label: l,
          done: false,
          streak: i + 2,
        }))
      : template === 'schedule' || template === 'calendar'
      ? (parsedItems.length ? parsedItems : ['Математика', 'Физика', 'Английский язык']).map((l, i) => ({
          id: `s-${i}`,
          label: l,
          done: false,
          timeLabel: `${String(9 + i * 2).padStart(2, '0')}:00`,
        }))
      : [];

  const cleanTitle = prompt
    .replace(/^(создай|сделай|собери|добавь)\s+(виджет\s+)?/i, '')
    .trim()
    .slice(0, 34);

  return {
    id: `w-${Date.now()}`,
    title: cleanTitle ? cleanTitle.charAt(0).toUpperCase() + cleanTitle.slice(1) : TEMPLATE_META[template].label,
    subtitle:
      template === 'countdown'
        ? `${days} дн. осталось`
        : template === 'timer'
        ? `${mins} мин.`
        : template === 'weather'
        ? 'Санкт-Петербург'
        : 'Koto Glass',
    template,
    items,
    noteBody: template === 'note' ? prompt : '',
    daysLeft: days,
    timerDurationSec: mins * 60,
    timerRemainingSec: mins * 60,
    timerRunning: false,
    progressCurrent: template === 'progress' ? 3 : 0,
    progressTotal: template === 'progress' ? 4 : Math.max(items.length, 4),
    weatherCity: template === 'weather' ? 'Санкт-Петербург' : '',
    weatherTempC: 19,
    weatherCondition: 'Ясно',
    weatherHighC: 21,
    weatherLowC: 14,
    style: {
      opacity: template === 'weather' ? 0.64 : 0.78,
      tint: TEMPLATE_META[template].defaultTint,
      size: template === 'weather' ? 'S' : 'M',
      cornerRadius: 28,
      showMascot: template !== 'weather',
      layout: 'expanded',
      contrast: 'auto',
      progressVisual: template === 'countdown' ? 'dots' : template === 'progress' ? 'bars' : 'ring',
    },
  };
}

function fmtTime(sec: number) {
  const s = Math.max(0, sec);
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
}

export const WidgetStudio: React.FC<{
  onNotify?: (msg: string) => void;
}> = ({ onNotify }) => {
  const [widgets, setWidgets] = useState<WebWidgetSpec[]>(() => {
    try {
      const saved = localStorage.getItem('koto_glass_widgets_v1');
      return saved ? JSON.parse(saved) : INITIAL_WIDGETS;
    } catch {
      return INITIAL_WIDGETS;
    }
  });
  const [draft, setDraft] = useState<WebWidgetSpec>(INITIAL_WIDGETS[1]);
  const [prompt, setPrompt] = useState('');
  const [bgMode, setBgMode] = useState<'dark' | 'slate' | 'light'>('dark');

  // Smart Game Mode & Adaptive Behavior preview toggles
  const [gameMode, setGameMode] = useState(true);
  const [homeOnly, setHomeOnly] = useState(false);
  const [nightSchedule, setNightSchedule] = useState(true);
  const [respectDnd, setRespectDnd] = useState(true);
  const [autoBattery, setAutoBattery] = useState(true);
  const [walkFreq, setWalkFreq] = useState<'off' | 'rare' | 'normal' | 'active'>('normal');

  useEffect(() => {
    try {
      localStorage.setItem('koto_glass_widgets_v1', JSON.stringify(widgets));
    } catch {
      // ignore storage errors
    }
  }, [widgets]);

  // Live ticking timers
  useEffect(() => {
    const id = window.setInterval(() => {
      setWidgets((prev) =>
        prev.map((w) =>
          w.timerRunning && w.timerRemainingSec > 0
            ? { ...w, timerRemainingSec: w.timerRemainingSec - 1 }
            : w
        )
      );
      setDraft((d) =>
        d.timerRunning && d.timerRemainingSec > 0
          ? { ...d, timerRemainingSec: d.timerRemainingSec - 1 }
          : d
      );
    }, 1000);
    return () => window.clearInterval(id);
  }, []);

  const bgClass = useMemo(() => {
    if (bgMode === 'light') return 'bg-gradient-to-br from-[#eef2f6] via-[#d7dee8] to-[#f4f6f9]';
    if (bgMode === 'slate') return 'bg-gradient-to-br from-[#1f2d3f] via-[#3d546f] to-[#1a2431]';
    return 'bg-gradient-to-br from-[#0e1116] via-[#1b222c] to-[#0c0f13]';
  }, [bgMode]);

  const mutateWidget = (id: string, fn: (w: WebWidgetSpec) => WebWidgetSpec) => {
    setWidgets((prev) => prev.map((w) => (w.id === id ? fn(w) : w)));
    setDraft((d) => (d.id === id ? fn(d) : d));
  };

  const handleGenerate = () => {
    if (!prompt.trim()) return;
    const next = generateLocalWidget(prompt.trim());
    setDraft(next);
    setPrompt('');
    onNotify?.(`Собран шаблон Koto Glass: «${next.title}»`);
  };

  const handleSave = () => {
    setWidgets((prev) => {
      const exists = prev.some((w) => w.id === draft.id);
      return exists ? prev.map((w) => (w.id === draft.id ? draft : w)) : [draft, ...prev];
    });
    onNotify?.(`Виджет «${draft.title}» сохранён и синхронизирован`);
  };

  const renderCard = (spec: WebWidgetSpec, isInteractive = true) => {
    const p = resolveGlassPalette(spec.style, bgMode);
    const isCompact = spec.style.layout === 'compact';
    const doneCount = spec.items.filter((i) => i.done).length;
    const pct =
      spec.template === 'progress'
        ? Math.round((spec.progressCurrent / Math.max(spec.progressTotal, 1)) * 100)
        : spec.template === 'countdown'
        ? Math.max(8, Math.min(100, Math.round(((90 - Math.min(spec.daysLeft, 90)) / 90) * 100)))
        : spec.items.length
        ? Math.round((doneCount / spec.items.length) * 100)
        : 0;

    return (
      <div
        key={spec.id}
        style={{
          background: p.bg,
          backgroundImage: p.sheen,
          borderColor: p.border,
          borderRadius: `${spec.style.cornerRadius}px`,
          color: p.text,
          boxShadow: p.shadow,
        }}
        className={`relative border backdrop-blur-xl transition-all duration-200 ${
          isCompact ? 'p-3.5' : 'p-5'
        } ${spec.style.size === 'S' ? 'max-w-[260px]' : 'w-full'}`}
      >
        <div className="flex items-center gap-2.5 mb-3">
          {spec.style.showMascot && (
            <img
              src="/koto/koto_front.png"
              alt="Koto"
              className="w-8 h-8 rounded-full object-contain shrink-0"
              referrerPolicy="no-referrer"
            />
          )}
          <div className="min-w-0 flex-1">
            <h4 className="font-semibold text-sm leading-tight truncate">{spec.title}</h4>
            {!isCompact && spec.subtitle && (
              <p className="text-[11px] truncate" style={{ color: p.muted }}>
                {spec.subtitle}
              </p>
            )}
          </div>
          {spec.template === 'weather' && <CloudSun className="w-5 h-5 shrink-0" style={{ color: p.muted }} />}
          {spec.template === 'calendar' && <Calendar className="w-4 h-4 shrink-0" style={{ color: p.muted }} />}
        </div>

        {(spec.template === 'checklist' || spec.template === 'reminder') && (
          <div className="space-y-2">
            {spec.items.slice(0, isCompact ? 2 : 5).map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() =>
                  isInteractive &&
                  mutateWidget(spec.id, (w) => ({
                    ...w,
                    items: w.items.map((it) => (it.id === item.id ? { ...it, done: !it.done } : it)),
                  }))
                }
                className="w-full flex items-center gap-2.5 text-left text-xs transition-opacity"
              >
                <span
                  className="w-4 h-4 rounded-full flex items-center justify-center border shrink-0 transition-colors"
                  style={{
                    backgroundColor: item.done ? p.accent : 'transparent',
                    borderColor: item.done ? p.accent : p.muted,
                    color: p.accentFg,
                  }}
                >
                  {item.done && <Check className="w-2.5 h-2.5" strokeWidth={3} />}
                </span>
                <span
                  className={`truncate ${item.done ? 'line-through opacity-65' : ''}`}
                  style={{ color: item.done ? p.muted : p.text }}
                >
                  {item.label}
                </span>
              </button>
            ))}
            <div className="pt-1 text-[11px] tabular-nums" style={{ color: p.muted }}>
              {doneCount}/{spec.items.length} выполнено
            </div>
          </div>
        )}

        {spec.template === 'habits' && (
          <div className="space-y-2">
            {spec.items.slice(0, isCompact ? 2 : 4).map((item) => (
              <button
                key={item.id}
                type="button"
                onClick={() =>
                  isInteractive &&
                  mutateWidget(spec.id, (w) => ({
                    ...w,
                    items: w.items.map((it) =>
                      it.id === item.id
                        ? { ...it, done: !it.done, streak: Math.max(0, (it.streak ?? 0) + (it.done ? -1 : 1)) }
                        : it
                    ),
                  }))
                }
                className="w-full flex items-center gap-2 text-left text-xs"
              >
                <span
                  className="w-4 h-4 rounded flex items-center justify-center shrink-0"
                  style={{ backgroundColor: item.done ? p.accent : p.chip, color: p.accentFg }}
                >
                  {item.done && <Check className="w-2.5 h-2.5" strokeWidth={3} />}
                </span>
                <span className="truncate flex-1">{item.label}</span>
                <span className="tabular-nums text-[11px]" style={{ color: p.muted }}>
                  {item.streak ?? 0} дн.
                </span>
              </button>
            ))}
          </div>
        )}

        {(spec.template === 'calendar' || spec.template === 'schedule') && (
          <div className="space-y-2.5">
            {spec.template === 'calendar' && (
              <div className="grid grid-cols-5 gap-1 text-center text-[10px] pb-1">
                {['ПН', 'ВТ', 'СР', 'ЧТ', 'ПТ'].map((d, idx) => (
                  <div
                    key={d}
                    className="py-1 rounded-xl tabular-nums"
                    style={{
                      backgroundColor: idx === 2 ? p.accent : 'transparent',
                      color: idx === 2 ? p.accentFg : p.muted,
                    }}
                  >
                    <div>{d}</div>
                    <div className="font-semibold text-xs">{18 + idx}</div>
                  </div>
                ))}
              </div>
            )}
            <div className="space-y-1.5">
              {spec.items.slice(0, isCompact ? 2 : 4).map((item) => (
                <div key={item.id} className="flex items-center gap-2 text-xs">
                  <span className="w-10 shrink-0 tabular-nums text-[11px]" style={{ color: p.muted }}>
                    {item.timeLabel || '—'}
                  </span>
                  <span className="truncate">{item.label}</span>
                </div>
              ))}
            </div>
          </div>
        )}

        {spec.template === 'timer' && (
          <div className="flex items-center justify-between gap-3">
            <div className="text-3xl font-semibold tabular-nums tracking-tight">
              {fmtTime(spec.timerRemainingSec)}
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() =>
                  isInteractive && mutateWidget(spec.id, (w) => ({ ...w, timerRunning: !w.timerRunning }))
                }
                className="px-3 py-1.5 rounded-xl text-xs font-medium flex items-center gap-1"
                style={{ backgroundColor: p.accent, color: p.accentFg }}
              >
                {spec.timerRunning ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
                {spec.timerRunning ? 'Пауза' : 'Старт'}
              </button>
              <button
                type="button"
                onClick={() =>
                  isInteractive &&
                  mutateWidget(spec.id, (w) => ({
                    ...w,
                    timerRunning: false,
                    timerRemainingSec: w.timerDurationSec,
                  }))
                }
                className="p-1.5 rounded-xl"
                style={{ backgroundColor: p.chip, color: p.text }}
                aria-label="Сброс таймера"
              >
                <RotateCcw className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        )}

        {(spec.template === 'countdown' || spec.template === 'progress') && (
          <div className="space-y-3">
            <div className="flex items-end justify-between">
              <div className="text-2xl font-semibold tabular-nums">
                {spec.template === 'countdown' ? `${spec.daysLeft} дн.` : `${pct}%`}
              </div>
              {spec.template === 'progress' && (
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={() =>
                      isInteractive &&
                      mutateWidget(spec.id, (w) => ({
                        ...w,
                        progressCurrent: Math.max(0, w.progressCurrent - 1),
                      }))
                    }
                    className="w-7 h-7 rounded-lg text-sm font-semibold"
                    style={{ backgroundColor: p.chip, color: p.text }}
                  >
                    −
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      isInteractive &&
                      mutateWidget(spec.id, (w) => ({
                        ...w,
                        progressCurrent: Math.min(w.progressTotal, w.progressCurrent + 1),
                      }))
                    }
                    className="w-7 h-7 rounded-lg text-sm font-semibold"
                    style={{ backgroundColor: p.accent, color: p.accentFg }}
                  >
                    +
                  </button>
                </div>
              )}
            </div>
            {spec.style.progressVisual === 'dots' && (
              <div className="grid grid-cols-12 gap-1.5">
                {Array.from({ length: 24 }).map((_, i) => (
                  <span
                    key={i}
                    className="w-2 h-2 rounded-full"
                    style={{
                      backgroundColor: i < Math.round((pct / 100) * 24) ? p.accent : p.track,
                    }}
                  />
                ))}
              </div>
            )}
            {spec.style.progressVisual === 'bars' && (
              <div className="flex items-center gap-1 h-7">
                {Array.from({ length: 18 }).map((_, i) => (
                  <span
                    key={i}
                    className="flex-1 h-full rounded-[3px]"
                    style={{
                      backgroundColor: i < Math.round((pct / 100) * 18) ? p.accent : p.track,
                    }}
                  />
                ))}
              </div>
            )}
            {spec.style.progressVisual === 'ring' && (
              <div className="flex items-center gap-3">
                <svg className="w-12 h-12 -rotate-90" viewBox="0 0 44 44">
                  <circle cx="22" cy="22" r="17" fill="none" stroke={p.track} strokeWidth="5" />
                  <circle
                    cx="22"
                    cy="22"
                    r="17"
                    fill="none"
                    stroke={p.accent}
                    strokeWidth="5"
                    strokeLinecap="round"
                    strokeDasharray={`${(pct / 100) * 106.8} 106.8`}
                  />
                </svg>
                <span className="text-xs tabular-nums" style={{ color: p.muted }}>
                  {spec.template === 'progress' ? `${spec.progressCurrent} из ${spec.progressTotal}` : `${pct}% пройдено`}
                </span>
              </div>
            )}
          </div>
        )}

        {spec.template === 'weather' && (
          <div className="text-center py-2 space-y-1">
            <div className="text-5xl font-light tracking-tight tabular-nums">{spec.weatherTempC}°</div>
            <div className="text-xs" style={{ color: p.muted }}>
              {spec.weatherCondition}
            </div>
            <div className="text-[11px] tabular-nums pt-1" style={{ color: p.muted }}>
              Макс {spec.weatherHighC}° · Мин {spec.weatherLowC}°
            </div>
          </div>
        )}

        {spec.template === 'note' && (
          <p className="text-xs leading-relaxed" style={{ color: p.text }}>
            {spec.noteBody || 'Лаконичная карточка заметки Koto Glass.'}
          </p>
        )}
      </div>
    );
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h2 className="text-2xl font-semibold tracking-tight text-neutral-900 dark:text-neutral-100">
            Виджеты Koto Glass
          </h2>
          <p className="text-sm text-neutral-500 dark:text-neutral-400 mt-1">
            Генератор интерактивных карточек Jetpack Glance из матового стекла без фиолетовых акцентов.
          </p>
        </div>
        <div className="flex items-center gap-1 p-1 rounded-xl bg-black/5 dark:bg-white/10">
          {(
            [
              ['dark', 'Тёмный фон'],
              ['slate', 'Сланец'],
              ['light', 'Светлый фон'],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              onClick={() => setBgMode(id)}
              className={`px-3 py-1.5 text-xs font-medium rounded-lg whitespace-nowrap transition-colors ${
                bgMode === id
                  ? 'bg-white dark:bg-neutral-800 text-neutral-900 dark:text-neutral-100 shadow-sm'
                  : 'text-neutral-600 dark:text-neutral-400'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      {/* Generator + Live Preview */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        <div className="lg:col-span-7 space-y-4">
          <div className="p-5 rounded-3xl bg-white/75 dark:bg-neutral-900/75 border border-black/8 dark:border-white/12 backdrop-blur-xl space-y-3">
            <label className="block text-sm font-medium text-neutral-900 dark:text-neutral-100">
              Текстовый запрос для генератора
            </label>
            <div className="flex gap-2">
              <input
                value={prompt}
                onChange={(e) => setPrompt(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && handleGenerate()}
                placeholder="Например: таймер 25 мин, привычки: вода, чтение, бег"
                className="flex-1 min-w-0 px-3.5 py-2.5 rounded-xl text-sm bg-black/5 dark:bg-white/8 text-neutral-900 dark:text-neutral-100 placeholder:text-neutral-400 focus:outline-none focus:ring-2 focus:ring-[#66744E]"
              />
              <button
                type="button"
                onClick={handleGenerate}
                className="px-4 py-2.5 rounded-xl text-sm font-medium bg-[#181c22] dark:bg-[#f0f3f6] text-white dark:text-[#14171c] flex items-center gap-1.5 whitespace-nowrap shrink-0"
              >
                <Wand2 className="w-4 h-4" />
                Создать
              </button>
            </div>
            <div className="flex flex-wrap gap-1.5 pt-1">
              {(Object.keys(TEMPLATE_META) as WebWidgetTemplate[]).map((tpl) => (
                <button
                  key={tpl}
                  type="button"
                  onClick={() =>
                    setDraft((d) => ({
                      ...d,
                      template: tpl,
                      title: TEMPLATE_META[tpl].label,
                      style: { ...d.style, tint: TEMPLATE_META[tpl].defaultTint },
                    }))
                  }
                  className={`px-3 py-1.5 rounded-xl text-xs whitespace-nowrap transition-colors ${
                    draft.template === tpl
                      ? 'bg-[#66744E] dark:bg-[#9BAA82] text-white dark:text-[#14180f] font-medium'
                      : 'bg-black/5 dark:bg-white/8 text-neutral-700 dark:text-neutral-300'
                  }`}
                >
                  {TEMPLATE_META[tpl].label}
                </button>
              ))}
            </div>
          </div>

          <div className={`rounded-[32px] p-7 sm:p-9 min-h-[260px] flex items-center justify-center ${bgClass}`}>
            <div className="w-full max-w-sm flex justify-center">{renderCard(draft)}</div>
          </div>
        </div>

        {/* Glass Editor Panel */}
        <div className="lg:col-span-5 p-5 rounded-3xl bg-white/75 dark:bg-neutral-900/75 border border-black/8 dark:border-white/12 backdrop-blur-xl space-y-4">
          <div className="flex items-center justify-between">
            <h3 className="text-sm font-semibold text-neutral-900 dark:text-neutral-100">Настройка стекла</h3>
            <button
              type="button"
              onClick={handleSave}
              className="px-3.5 py-1.5 rounded-xl text-xs font-medium bg-[#66744E] dark:bg-[#9BAA82] text-white dark:text-[#14180f] flex items-center gap-1 whitespace-nowrap"
            >
              <Plus className="w-3.5 h-3.5" />
              Сохранить
            </button>
          </div>

          <input
            value={draft.title}
            onChange={(e) => setDraft({ ...draft, title: e.target.value })}
            className="w-full px-3 py-2 rounded-xl text-sm bg-black/5 dark:bg-white/8 text-neutral-900 dark:text-neutral-100"
            placeholder="Заголовок виджета"
          />

          <div className="space-y-1.5">
            <div className="text-xs text-neutral-500 dark:text-neutral-400">Оттенок стекла</div>
            <div className="flex flex-wrap gap-1.5">
              {TINT_OPTIONS.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setDraft({ ...draft, style: { ...draft.style, tint: t.id } })}
                  className={`px-2.5 py-1.5 rounded-xl text-xs flex items-center gap-1.5 border ${
                    draft.style.tint === t.id
                      ? 'border-[#66744E] dark:border-[#9BAA82] bg-black/5 dark:bg-white/10 font-medium'
                      : 'border-transparent bg-black/4 dark:bg-white/6'
                  }`}
                >
                  <span className="w-3 h-3 rounded-full border border-black/15" style={{ backgroundColor: t.swatch }} />
                  {t.label}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3 text-xs">
            <label className="space-y-1">
              <div className="text-neutral-500 dark:text-neutral-400 tabular-nums">
                Прозрачность: {Math.round(draft.style.opacity * 100)}%
              </div>
              <input
                type="range"
                min={0.25}
                max={0.96}
                step={0.02}
                value={draft.style.opacity}
                onChange={(e) => setDraft({ ...draft, style: { ...draft.style, opacity: Number(e.target.value) } })}
                className="w-full accent-[#66744E]"
              />
            </label>
            <label className="space-y-1">
              <div className="text-neutral-500 dark:text-neutral-400 tabular-nums">
                Скругление: {draft.style.cornerRadius} dp
              </div>
              <input
                type="range"
                min={24}
                max={32}
                step={1}
                value={draft.style.cornerRadius}
                onChange={(e) =>
                  setDraft({ ...draft, style: { ...draft.style, cornerRadius: Number(e.target.value) } })
                }
                className="w-full accent-[#66744E]"
              />
            </label>
          </div>

          <div className="grid grid-cols-2 gap-2 text-xs">
            <div className="flex gap-1 p-1 rounded-xl bg-black/5 dark:bg-white/8">
              {(['S', 'M', 'L'] as WebWidgetSize[]).map((sz) => (
                <button
                  key={sz}
                  type="button"
                  onClick={() => setDraft({ ...draft, style: { ...draft.style, size: sz } })}
                  className={`flex-1 py-1 rounded-lg ${
                    draft.style.size === sz ? 'bg-white dark:bg-neutral-800 shadow-sm font-semibold' : ''
                  }`}
                >
                  {sz}
                </button>
              ))}
            </div>
            <div className="flex gap-1 p-1 rounded-xl bg-black/5 dark:bg-white/8">
              {(['compact', 'expanded'] as WebWidgetLayout[]).map((lm) => (
                <button
                  key={lm}
                  type="button"
                  onClick={() => setDraft({ ...draft, style: { ...draft.style, layout: lm } })}
                  className={`flex-1 py-1 rounded-lg ${
                    draft.style.layout === lm ? 'bg-white dark:bg-neutral-800 shadow-sm font-semibold' : ''
                  }`}
                >
                  {lm === 'compact' ? 'Комп.' : 'Расш.'}
                </button>
              ))}
            </div>
          </div>

          {(draft.template === 'countdown' || draft.template === 'progress') && (
            <div className="flex gap-1 p-1 rounded-xl bg-black/5 dark:bg-white/8 text-xs">
              {(
                [
                  ['dots', 'Точки'],
                  ['bars', 'Полосы'],
                  ['ring', 'Кольцо'],
                ] as const
              ).map(([pv, label]) => (
                <button
                  key={pv}
                  type="button"
                  onClick={() => setDraft({ ...draft, style: { ...draft.style, progressVisual: pv } })}
                  className={`flex-1 py-1 rounded-lg ${
                    draft.style.progressVisual === pv ? 'bg-white dark:bg-neutral-800 shadow-sm font-semibold' : ''
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          )}

          <label className="flex items-center justify-between text-xs text-neutral-700 dark:text-neutral-300 pt-1">
            <span>Миниатюра маскота Koto</span>
            <input
              type="checkbox"
              checked={draft.style.showMascot}
              onChange={(e) => setDraft({ ...draft, style: { ...draft.style, showMascot: e.target.checked } })}
              className="w-4 h-4 accent-[#66744E]"
            />
          </label>
        </div>
      </div>

      {/* Saved Gallery inspired by user reference */}
      <div className={`rounded-[32px] p-6 sm:p-8 ${bgClass}`}>
        <div className="flex items-center justify-between mb-4">
          <h3 className={`text-sm font-semibold ${bgMode === 'light' ? 'text-neutral-900' : 'text-neutral-100'}`}>
            Галерея сохранённых виджетов · {widgets.length}
          </h3>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-4 items-start">
          {widgets.map((w) => (
            <div key={w.id} className="space-y-2">
              {renderCard(w)}
              <div className="flex justify-end gap-1 px-1">
                <button
                  type="button"
                  onClick={() => setDraft(w)}
                  className={`p-1.5 rounded-lg ${
                    bgMode === 'light'
                      ? 'text-neutral-600 hover:bg-black/8'
                      : 'text-neutral-300 hover:bg-white/10'
                  }`}
                  aria-label="Редактировать"
                >
                  <Edit3 className="w-3.5 h-3.5" />
                </button>
                <button
                  type="button"
                  onClick={() => setWidgets((prev) => prev.filter((item) => item.id !== w.id))}
                  className="p-1.5 rounded-lg text-rose-400 hover:bg-rose-500/15"
                  aria-label="Удалить"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* Smart Game Mode & Adaptive Behavior overview */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <div className="p-5 rounded-3xl bg-white/75 dark:bg-neutral-900/75 border border-black/8 dark:border-white/12 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-neutral-900 dark:text-neutral-100">
            <Gamepad2 className="w-4 h-4 text-[#66744E] dark:text-[#9BAA82]" />
            Умный игровой режим
          </div>
          <label className="flex items-center justify-between text-xs text-neutral-700 dark:text-neutral-300">
            <span>Скрывать в играх (UsageStatsManager, локально)</span>
            <input type="checkbox" checked={gameMode} onChange={(e) => setGameMode(e.target.checked)} className="w-4 h-4 accent-[#66744E]" />
          </label>
          <label className="flex items-center justify-between text-xs text-neutral-700 dark:text-neutral-300">
            <span>Показывать только на рабочем столе</span>
            <input type="checkbox" checked={homeOnly} onChange={(e) => setHomeOnly(e.target.checked)} className="w-4 h-4 accent-[#66744E]" />
          </label>
          <p className="text-[11px] text-neutral-500 dark:text-neutral-400">
            При скрытии цикл анимации полностью останавливается, сохраняя активные таймеры и напоминания.
          </p>
        </div>

        <div className="p-5 rounded-3xl bg-white/75 dark:bg-neutral-900/75 border border-black/8 dark:border-white/12 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-neutral-900 dark:text-neutral-100">
            <Moon className="w-4 h-4 text-[#66744E] dark:text-[#9BAA82]" />
            Адаптивное поведение
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs text-neutral-700 dark:text-neutral-300">
            <label className="flex items-center gap-2">
              <input type="checkbox" checked={nightSchedule} onChange={(e) => setNightSchedule(e.target.checked)} className="accent-[#66744E]" />
              Ночной сон (23:00–07:00)
            </label>
            <label className="flex items-center gap-2">
              <input type="checkbox" checked={autoBattery} onChange={(e) => setAutoBattery(e.target.checked)} className="accent-[#66744E]" />
              Экономия при низком заряде
            </label>
            <label className="flex items-center gap-2">
              <input type="checkbox" checked={respectDnd} onChange={(e) => setRespectDnd(e.target.checked)} className="accent-[#66744E]" />
              Тишина в «Не беспокоить»
            </label>
          </div>
          <div className="flex gap-1 p-1 rounded-xl bg-black/5 dark:bg-white/8 text-xs">
            {(
              [
                ['off', 'Без прогулок'],
                ['rare', 'Редко'],
                ['normal', 'Обычно'],
                ['active', 'Активно'],
              ] as const
            ).map(([id, label]) => (
              <button
                key={id}
                type="button"
                onClick={() => setWalkFreq(id)}
                className={`flex-1 py-1 rounded-lg whitespace-nowrap ${
                  walkFreq === id ? 'bg-white dark:bg-neutral-800 shadow-sm font-semibold' : ''
                }`}
              >
                {label}
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
