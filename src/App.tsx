/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, { useEffect, useRef, useState } from 'react';
import {
  Check,
  Download,
  ExternalLink,
  Layers,
  Mic,
  MicOff,
  Moon,
  Plus,
  Send,
  Sun,
  Trash2,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { KotoMascotStage } from './components/KotoMascotStage';
import { AndroidProjectExplorer } from './components/AndroidProjectExplorer';
import { AI_PROVIDERS, MASCOT_STATES, type MascotStateId } from './data/kotoConfig';

type TabId = 'companion' | 'tools' | 'memory' | 'providers' | 'project';

interface NoteItem {
  id: string;
  title: string;
  body: string;
  updatedAt: string;
}

interface TaskItem {
  id: string;
  title: string;
  done: boolean;
}

interface MemoryItem {
  id: string;
  category: 'Предпочтения' | 'О пользователе' | 'Инструкции ИИ' | 'Характер Koto';
  key: string;
  value: string;
  enabledForAi: boolean;
}

interface ChatMsg {
  id: string;
  role: 'user' | 'assistant';
  text: string;
  provider?: string;
}

interface SpeechRecognitionLike {
  lang: string;
  interimResults: boolean;
  onresult: ((ev: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null;
  onerror: (() => void) | null;
  onend: (() => void) | null;
  start: () => void;
  stop: () => void;
}

const DEFAULT_NOTES: NoteItem[] = [
  {
    id: 'n1',
    title: 'Подготовка к сборке Android',
    body: 'Загрузить архив в репозиторий GitHub (включая .github/workflows/) и запустить Build Debug APK.',
    updatedAt: 'Сегодня',
  },
];

const DEFAULT_TASKS: TaskItem[] = [
  { id: 't1', title: 'Проверить анимации и ракурсы Koto', done: false },
  { id: 't2', title: 'Скачать ZIP-архив для GitHub Actions', done: false },
];

const DEFAULT_MEMORY: MemoryItem[] = [
  {
    id: 'm1',
    category: 'Предпочтения',
    key: 'Язык общения',
    value: 'Русский',
    enabledForAi: true,
  },
  {
    id: 'm2',
    category: 'Характер Koto',
    key: 'Тон ответов',
    value: 'Спокойный, ясный и дружелюбный, без лишнего шума',
    enabledForAi: true,
  },
];

export default function App() {
  const [dark, setDark] = useState<boolean>(() => {
    try {
      const saved = localStorage.getItem('koto_theme');
      if (saved) return saved === 'dark';
      return window.matchMedia('(prefers-color-scheme: dark)').matches;
    } catch {
      return false;
    }
  });

  const [activeTab, setActiveTab] = useState<TabId>('companion');
  const [mascotState, setMascotState] = useState<MascotStateId>('idle');
  const [isSpeaking, setIsSpeaking] = useState(false);
  const [isListening, setIsListening] = useState(false);
  const [ttsEnabled, setTtsEnabled] = useState(true);
  const [speechRate, setSpeechRate] = useState(1.0);
  const [micEnabled, setMicEnabled] = useState(true);

  // Floating overlay simulation state
  const [floatingMode, setFloatingMode] = useState(false);
  const [overlaySize, setOverlaySize] = useState(128);
  const [overlayOpacity, setOverlayOpacity] = useState(0.96);
  const [snapToEdge, setSnapToEdge] = useState(true);
  const [overlayPos, setOverlayPos] = useState({ x: 24, y: 120 });
  const dragRef = useRef<{ dx: number; dy: number; dragging: boolean }>({ dx: 0, dy: 0, dragging: false });

  // Persistent companion data
  const [notes, setNotes] = useState<NoteItem[]>(() => {
    try {
      const raw = localStorage.getItem('koto_notes');
      return raw ? JSON.parse(raw) : DEFAULT_NOTES;
    } catch {
      return DEFAULT_NOTES;
    }
  });
  const [tasks, setTasks] = useState<TaskItem[]>(() => {
    try {
      const raw = localStorage.getItem('koto_tasks');
      return raw ? JSON.parse(raw) : DEFAULT_TASKS;
    } catch {
      return DEFAULT_TASKS;
    }
  });
  const [memory, setMemory] = useState<MemoryItem[]>(() => {
    try {
      const raw = localStorage.getItem('koto_memory');
      return raw ? JSON.parse(raw) : DEFAULT_MEMORY;
    } catch {
      return DEFAULT_MEMORY;
    }
  });
  const [shareMemoryWithAi, setShareMemoryWithAi] = useState(false);
  const [confirmDeleteMemory, setConfirmDeleteMemory] = useState<MemoryItem | null>(null);

  // Live countdown timer
  const [timerSeconds, setTimerSeconds] = useState(0);
  const [timerRunning, setTimerRunning] = useState(false);
  const [timerNotice, setTimerNotice] = useState<string | null>(null);

  // Chat state
  const [selectedProviderId, setSelectedProviderId] = useState('gemini');
  const [sessionApiKey, setSessionApiKey] = useState('');
  const [customBaseUrl, setCustomBaseUrl] = useState(AI_PROVIDERS[1].baseUrl);
  const [customModel, setCustomModel] = useState(AI_PROVIDERS[1].defaultModel);
  const [chatInput, setChatInput] = useState('');
  const [chatBusy, setChatBusy] = useState(false);
  const [messages, setMessages] = useState<ChatMsg[]>([
    {
      id: 'welcome',
      role: 'assistant',
      text: 'Привет, я Koto. Можете погладить меня, проверить все 18 анимаций, поработать с заметками и задачами или открыть раздел «Проект», чтобы скачать готовый Android-архив для GitHub Actions.',
      provider: 'Koto',
    },
  ]);

  // Forms
  const [noteTitle, setNoteTitle] = useState('');
  const [noteBody, setNoteBody] = useState('');
  const [taskTitle, setTaskTitle] = useState('');
  const [memCat, setMemCat] = useState<MemoryItem['category']>('Предпочтения');
  const [memKey, setMemKey] = useState('');
  const [memVal, setMemVal] = useState('');

  const resetTimerRef = useRef<number | null>(null);
  const recognitionRef = useRef<SpeechRecognitionLike | null>(null);

  const activeProvider = AI_PROVIDERS.find((p) => p.id === selectedProviderId) ?? AI_PROVIDERS[1];

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark);
    try {
      localStorage.setItem('koto_theme', dark ? 'dark' : 'light');
    } catch {
      // ignore storage quota errors
    }
  }, [dark]);

  useEffect(() => {
    try {
      localStorage.setItem('koto_notes', JSON.stringify(notes));
      localStorage.setItem('koto_tasks', JSON.stringify(tasks));
      localStorage.setItem('koto_memory', JSON.stringify(memory));
    } catch {
      // ignore
    }
  }, [notes, tasks, memory]);

  useEffect(() => {
    if (!timerRunning) return;
    const id = window.setInterval(() => {
      setTimerSeconds((prev) => {
        if (prev <= 1) {
          setTimerRunning(false);
          setTimerNotice('Таймер завершён!');
          flashMascot('surprise', 2200);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => window.clearInterval(id);
  }, [timerRunning]);

  const flashMascot = (next: MascotStateId, durationMs = 1700) => {
    if (resetTimerRef.current) window.clearTimeout(resetTimerRef.current);
    setMascotState(next);
    resetTimerRef.current = window.setTimeout(() => {
      setMascotState('idle');
    }, durationMs);
  };

  const speakText = (text: string) => {
    if (!ttsEnabled || typeof window === 'undefined' || !('speechSynthesis' in window)) return;
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(text.replace(/[*_`#]/g, ''));
    utter.lang = 'ru-RU';
    utter.rate = speechRate;
    utter.onstart = () => setIsSpeaking(true);
    utter.onend = () => setIsSpeaking(false);
    utter.onerror = () => setIsSpeaking(false);
    window.speechSynthesis.speak(utter);
  };

  const toggleListening = () => {
    if (!micEnabled) return;
    if (isListening) {
      recognitionRef.current?.stop();
      setIsListening(false);
      return;
    }
    const w = window as unknown as {
      SpeechRecognition?: new () => SpeechRecognitionLike;
      webkitSpeechRecognition?: new () => SpeechRecognitionLike;
    };
    const Rec = w.SpeechRecognition || w.webkitSpeechRecognition;
    if (!Rec) {
      setMessages((m) => [
        ...m,
        {
          id: String(Date.now()),
          role: 'assistant',
          text: 'Распознавание речи не поддерживается в этом браузере. В нативном Android-приложении оно работает через системный SpeechRecognizer.',
        },
      ]);
      return;
    }
    const rec = new Rec();
    rec.lang = 'ru-RU';
    rec.interimResults = false;
    rec.onresult = (ev) => {
      const text = ev.results?.[0]?.[0]?.transcript ?? '';
      if (text) setChatInput(text);
    };
    rec.onerror = () => setIsListening(false);
    rec.onend = () => setIsListening(false);
    recognitionRef.current = rec;
    setIsListening(true);
    rec.start();
  };

  const handleSelectProvider = (id: string) => {
    setSelectedProviderId(id);
    const spec = AI_PROVIDERS.find((p) => p.id === id);
    if (spec) {
      setCustomBaseUrl(spec.baseUrl);
      setCustomModel(spec.defaultModel);
    }
  };

  const sendMessage = async () => {
    const prompt = chatInput.trim();
    if (!prompt || chatBusy) return;
    setChatInput('');
    setMessages((prev) => [...prev, { id: `u_${Date.now()}`, role: 'user', text: prompt }]);
    setMascotState('thinking');
    setChatBusy(true);

    const lower = prompt.toLowerCase();
    // Safe local commands work offline even without API key
    if (lower.startsWith('задача ') || lower.startsWith('добавь задачу ')) {
      const title = prompt.replace(/^(добавь задачу|задача)\s+/i, '').trim();
      setTasks((prev) => [{ id: `t_${Date.now()}`, title, done: false }, ...prev]);
      const reply = `Добавил задачу «${title}» в список дел.`;
      setMessages((prev) => [...prev, { id: `a_${Date.now()}`, role: 'assistant', text: reply, provider: 'Koto' }]);
      speakText(reply);
      flashMascot('joy', 1500);
      setChatBusy(false);
      return;
    }

    if (lower.includes('таймер')) {
      const match = lower.match(/(\d+)/);
      const mins = match ? Math.max(1, Math.min(180, parseInt(match[1], 10))) : 5;
      setTimerSeconds(mins * 60);
      setTimerRunning(true);
      setTimerNotice(null);
      const reply = `Запустил таймер на ${mins} мин.`;
      setMessages((prev) => [...prev, { id: `a_${Date.now()}`, role: 'assistant', text: reply, provider: 'Koto' }]);
      speakText(reply);
      flashMascot('surprise', 1500);
      setChatBusy(false);
      return;
    }

    // If user entered a session API key in Providers, make a real API call
    if (sessionApiKey.trim()) {
      try {
        const consented = shareMemoryWithAi
          ? memory.filter((m) => m.enabledForAi).map((m) => `${m.key}: ${m.value}`).join('; ')
          : '';
        const sysPrompt =
          'Ты — Koto, спокойный и дружелюбный ИИ-компаньон. Отвечай кратко и по делу на русском языке.' +
          (consented ? ` Контекст пользователя: ${consented}` : '');
        const cleanBase = customBaseUrl.trim().replace(/\/+$/, '');
        let answer = '';

        if (activeProvider.id === 'gemini') {
          const modelPath = customModel.startsWith('models/') ? customModel : `models/${customModel}`;
          const res = await fetch(`${cleanBase}/${modelPath}:generateContent?key=${encodeURIComponent(sessionApiKey.trim())}`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
              systemInstruction: { parts: [{ text: sysPrompt }] },
              contents: [{ role: 'user', parts: [{ text: prompt }] }],
            }),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const data = await res.json();
          answer = data?.candidates?.[0]?.content?.parts?.[0]?.text ?? 'Пустой ответ.';
        } else if (activeProvider.id === 'anthropic') {
          const res = await fetch(`${cleanBase}/messages`, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'x-api-key': sessionApiKey.trim(),
              'anthropic-version': '2023-06-01',
            },
            body: JSON.stringify({
              model: customModel,
              max_tokens: 1024,
              system: sysPrompt,
              messages: [{ role: 'user', content: prompt }],
            }),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const data = await res.json();
          answer = data?.content?.[0]?.text ?? 'Пустой ответ.';
        } else {
          const res = await fetch(`${cleanBase}/chat/completions`, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              Authorization: `Bearer ${sessionApiKey.trim()}`,
            },
            body: JSON.stringify({
              model: customModel,
              messages: [
                { role: 'system', content: sysPrompt },
                { role: 'user', content: prompt },
              ],
            }),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const data = await res.json();
          answer = data?.choices?.[0]?.message?.content ?? 'Пустой ответ.';
        }

        setMessages((prev) => [
          ...prev,
          { id: `a_${Date.now()}`, role: 'assistant', text: answer, provider: activeProvider.name },
        ]);
        speakText(answer);
        flashMascot('joy', 1600);
      } catch (err) {
        const msg = `Не удалось обратиться к ${activeProvider.name}: ${err instanceof Error ? err.message : 'проверьте ключ и CORS'}.`;
        setMessages((prev) => [...prev, { id: `a_${Date.now()}`, role: 'assistant', text: msg, provider: activeProvider.name }]);
        flashMascot('confused', 1900);
      } finally {
        setChatBusy(false);
      }
      return;
    }

    // Helpful guidance when no API key is entered yet
    const offlineReply =
      `Понял вас! Чтобы Koto отвечал через ${activeProvider.name}, укажите временный API-ключ во вкладке «Провайдеры». ` +
      `Также уже сейчас можно писать команды вроде «задача купить тетрадь» или «таймер 10 минут», а полный Android-проект доступен во вкладке «Проект».`;
    window.setTimeout(() => {
      setMessages((prev) => [...prev, { id: `a_${Date.now()}`, role: 'assistant', text: offlineReply, provider: 'Koto' }]);
      speakText(offlineReply);
      flashMascot('curious', 1600);
      setChatBusy(false);
    }, 350);
  };

  const exportMemoryJson = () => {
    const dump = JSON.stringify({ exportedAt: new Date().toISOString(), memory, notes, tasks }, null, 2);
    const blob = new Blob([dump], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'koto-memory-export.json';
    a.click();
    URL.revokeObjectURL(url);
  };

  const formatTimer = (sec: number) => {
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  };

  const navItems: Array<{ id: TabId; label: string }> = [
    { id: 'companion', label: 'Компаньон' },
    { id: 'tools', label: 'Инструменты' },
    { id: 'memory', label: 'Память' },
    { id: 'providers', label: 'Провайдеры' },
    { id: 'project', label: 'Проект' },
  ];

  const onOverlayPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    dragRef.current = {
      dx: e.clientX - overlayPos.x,
      dy: e.clientY - overlayPos.y,
      dragging: true,
    };
    e.currentTarget.setPointerCapture(e.pointerId);
  };

  const onOverlayPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!dragRef.current.dragging) return;
    setOverlayPos({
      x: Math.max(8, Math.min(window.innerWidth - overlaySize - 8, e.clientX - dragRef.current.dx)),
      y: Math.max(64, Math.min(window.innerHeight - overlaySize - 8, e.clientY - dragRef.current.dy)),
    });
  };

  const onOverlayPointerUp = () => {
    dragRef.current.dragging = false;
    if (snapToEdge) {
      setOverlayPos((prev) => ({
        x: prev.x + overlaySize / 2 < window.innerWidth / 2 ? 16 : window.innerWidth - overlaySize - 16,
        y: prev.y,
      }));
    }
  };

  return (
    <div className="min-h-screen koto-canvas-bg text-neutral-900 dark:text-neutral-100 flex flex-col">
      {/* Strict 3-zone Top Bar Contract */}
      <header className="sticky top-0 z-30 border-b border-black/8 dark:border-white/10 backdrop-blur-xl bg-white/65 dark:bg-[#14171b]/75">
        <div className="max-w-7xl mx-auto px-5 sm:px-8 h-16 flex items-center justify-between gap-8">
          <a
            href="#top"
            onClick={(e) => {
              e.preventDefault();
              setActiveTab('companion');
            }}
            className="text-xl font-semibold tracking-tight text-neutral-900 dark:text-white whitespace-nowrap shrink-0"
          >
            Koto
          </a>

          <nav className="hidden md:flex items-center gap-7 text-sm font-medium text-neutral-600 dark:text-neutral-400">
            {navItems.map((item) => (
              <button
                key={item.id}
                onClick={() => setActiveTab(item.id)}
                className={`py-1 whitespace-nowrap shrink-0 transition-colors cursor-pointer border-b ${
                  activeTab === item.id
                    ? 'text-neutral-900 dark:text-white border-[#7b8862]'
                    : 'border-transparent hover:text-neutral-900 dark:hover:text-white'
                }`}
              >
                {item.label}
              </button>
            ))}
          </nav>

          <a
            href="/downloads/koto-android-companion.zip"
            download="koto-android-companion.zip"
            className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-xs font-medium hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
          >
            <Download className="w-3.5 h-3.5" />
            Скачать ZIP
          </a>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 max-w-7xl w-full mx-auto px-5 sm:px-8 py-6 pb-24 md:pb-12">
        {/* Compact workspace utility strip (outside header to honor Top Bar Contract) */}
        <div className="flex flex-wrap items-center justify-between gap-4 mb-6">
          <div className="text-xs text-neutral-600 dark:text-neutral-400 flex flex-wrap items-center gap-2">
            <span>Kotlin · Jetpack Compose · Material 3</span>
            <span aria-hidden="true">·</span>
            <span>10 ИИ-провайдеров</span>
            <span aria-hidden="true">·</span>
            <span>Android Keystore</span>
            <span aria-hidden="true">·</span>
            <span>GitHub Actions APK</span>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={() => setFloatingMode((v) => !v)}
              className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-medium transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                floatingMode
                  ? 'bg-[#6b7752] text-white'
                  : 'glass-panel text-neutral-800 dark:text-neutral-200 hover:opacity-85'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
              {floatingMode ? 'Свернуть плавающий режим' : 'Плавающий режим'}
            </button>
            <button
              onClick={() => setDark((d) => !d)}
              aria-label="Переключить тему"
              className="w-9 h-9 rounded-xl glass-panel flex items-center justify-center text-neutral-700 dark:text-neutral-200 hover:opacity-85 transition-opacity cursor-pointer"
            >
              {dark ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            </button>
          </div>
        </div>

        {timerNotice && (
          <div className="mb-5 glass-panel rounded-2xl px-5 py-3.5 flex items-center justify-between text-sm">
            <span>{timerNotice}</span>
            <button onClick={() => setTimerNotice(null)} className="cursor-pointer opacity-70 hover:opacity-100">
              <X className="w-4 h-4" />
            </button>
          </div>
        )}

        {/* TAB 1: COMPANION */}
        {activeTab === 'companion' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-stretch">
            <section className="lg:col-span-5 glass-panel rounded-3xl p-6 flex flex-col justify-between gap-5">
              <div className="space-y-1">
                <h1 className="text-3xl font-semibold tracking-tight text-balance">
                  Koto — личный ИИ-компаньон
                </h1>
                <p className="text-sm text-neutral-600 dark:text-neutral-400">
                  Оригинальная внешность из вашего референса. Нажмите, чтобы поздороваться, или погладьте мышью / пальцем.
                </p>
              </div>

              <div className="flex items-center justify-center py-2">
                <KotoMascotStage
                  state={mascotState}
                  isSpeaking={isSpeaking}
                  size={296}
                  onTap={() => flashMascot(mascotState === 'sleep' ? 'wake' : 'joy', 1500)}
                  onPet={() => flashMascot('purr', 1800)}
                />
              </div>

              <div className="space-y-2.5">
                <div className="flex items-center justify-between text-xs text-neutral-500 dark:text-neutral-400">
                  <span>Анимации (18 состояний)</span>
                  <span className="font-medium text-neutral-800 dark:text-neutral-200">
                    {MASCOT_STATES.find((s) => s.id === mascotState)?.label}
                  </span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {MASCOT_STATES.map((st) => (
                    <button
                      key={st.id}
                      onClick={() => setMascotState(st.id)}
                      className={`px-2.5 py-1.5 text-xs rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                        mascotState === st.id
                          ? 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                          : 'bg-black/[0.04] dark:bg-white/[0.06] text-neutral-700 dark:text-neutral-300 hover:bg-black/[0.08] dark:hover:bg-white/[0.11]'
                      }`}
                    >
                      {st.label}
                    </button>
                  ))}
                </div>
              </div>
            </section>

            <section className="lg:col-span-7 glass-panel rounded-3xl p-6 flex flex-col min-h-[540px]">
              <div className="flex items-center justify-between gap-4 pb-4 border-b border-black/8 dark:border-white/10">
                <div>
                  <h2 className="text-lg font-semibold">Диалог с Koto</h2>
                  <p className="text-xs text-neutral-500 dark:text-neutral-400">
                    {activeProvider.name} · {sessionApiKey ? 'подключён временный ключ сессии' : 'локальные команды и превью'}
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => setTtsEnabled((v) => !v)}
                    aria-label="Озвучка ответов"
                    className="w-10 h-10 rounded-xl bg-black/[0.04] dark:bg-white/[0.06] flex items-center justify-center cursor-pointer hover:opacity-80"
                  >
                    {ttsEnabled ? <Volume2 className="w-4 h-4" /> : <VolumeX className="w-4 h-4 opacity-50" />}
                  </button>
                </div>
              </div>

              <div className="flex-1 overflow-y-auto py-4 space-y-3.5 max-h-[380px]">
                {messages.map((msg) => {
                  const isUser = msg.role === 'user';
                  return (
                    <div key={msg.id} className={`flex ${isUser ? 'justify-end' : 'justify-start'}`}>
                      <div
                        className={`max-w-[85%] rounded-2xl px-4 py-3 text-sm leading-relaxed ${
                          isUser
                            ? 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                            : 'bg-black/[0.04] dark:bg-white/[0.06] text-neutral-900 dark:text-neutral-100'
                        }`}
                      >
                        <div className="text-[11px] opacity-60 mb-1">
                          {isUser ? 'Вы' : msg.provider ?? 'Koto'}
                        </div>
                        <p className="whitespace-pre-wrap">{msg.text}</p>
                      </div>
                    </div>
                  );
                })}
                {chatBusy && (
                  <div className="text-xs text-neutral-500 dark:text-neutral-400 px-1">Koto готовит ответ…</div>
                )}
              </div>

              <div className="pt-3 border-t border-black/8 dark:border-white/10 space-y-3">
                <div className="flex flex-wrap gap-2">
                  <button
                    onClick={() => setChatInput('Задача повторить конспект по алгоритмам')}
                    className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 cursor-pointer"
                  >
                    Добавить задачу
                  </button>
                  <button
                    onClick={() => setChatInput('Поставь таймер 10 минут')}
                    className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 cursor-pointer"
                  >
                    Таймер 10 мин
                  </button>
                  <button
                    onClick={() => setActiveTab('project')}
                    className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 cursor-pointer"
                  >
                    Открыть Android-проект
                  </button>
                </div>

                <div className="flex items-center gap-2">
                  <button
                    onClick={toggleListening}
                    aria-label="Голосовой ввод"
                    className={`w-11 h-11 rounded-xl flex items-center justify-center shrink-0 cursor-pointer transition-colors ${
                      isListening
                        ? 'bg-[#6b7752] text-white'
                        : 'bg-black/[0.05] dark:bg-white/[0.07] text-neutral-800 dark:text-neutral-200'
                    }`}
                  >
                    {isListening ? <MicOff className="w-4 h-4" /> : <Mic className="w-4 h-4" />}
                  </button>
                  <input
                    type="text"
                    value={chatInput}
                    onChange={(e) => setChatInput(e.target.value)}
                    onKeyDown={(e) => e.key === 'Enter' && sendMessage()}
                    placeholder="Напишите Koto или продиктуйте голосом…"
                    className="flex-1 h-11 px-4 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] placeholder:text-neutral-500 outline-none focus:ring-2 focus:ring-[#7b8862]/60"
                  />
                  <button
                    onClick={sendMessage}
                    disabled={chatBusy}
                    aria-label="Отправить"
                    className="h-11 px-4 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 flex items-center justify-center shrink-0 hover:opacity-90 disabled:opacity-50 cursor-pointer"
                  >
                    <Send className="w-4 h-4" />
                  </button>
                </div>
              </div>
            </section>
          </div>
        )}

        {/* TAB 2: EVERYDAY TOOLS */}
        {activeTab === 'tools' && (
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            <section className="glass-panel rounded-3xl p-6 space-y-4">
              <h2 className="text-lg font-semibold">Задачи</h2>
              <div className="flex gap-2">
                <input
                  value={taskTitle}
                  onChange={(e) => setTaskTitle(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && taskTitle.trim()) {
                      setTasks([{ id: `t_${Date.now()}`, title: taskTitle.trim(), done: false }, ...tasks]);
                      setTaskTitle('');
                    }
                  }}
                  placeholder="Новая задача…"
                  className="flex-1 px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                />
                <button
                  onClick={() => {
                    if (!taskTitle.trim()) return;
                    setTasks([{ id: `t_${Date.now()}`, title: taskTitle.trim(), done: false }, ...tasks]);
                    setTaskTitle('');
                  }}
                  className="w-10 h-10 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 flex items-center justify-center cursor-pointer"
                >
                  <Plus className="w-4 h-4" />
                </button>
              </div>
              <div className="space-y-2">
                {tasks.map((task) => (
                  <div
                    key={task.id}
                    className="flex items-center gap-3 py-2.5 px-3 rounded-xl bg-black/[0.03] dark:bg-white/[0.04]"
                  >
                    <button
                      onClick={() => setTasks(tasks.map((t) => (t.id === task.id ? { ...t, done: !t.done } : t)))}
                      className={`w-5 h-5 rounded-md border flex items-center justify-center shrink-0 cursor-pointer ${
                        task.done
                          ? 'bg-[#6b7752] border-[#6b7752] text-white'
                          : 'border-neutral-400 dark:border-neutral-600'
                      }`}
                    >
                      {task.done && <Check className="w-3.5 h-3.5" />}
                    </button>
                    <span className={`flex-1 text-sm ${task.done ? 'line-through opacity-55' : ''}`}>
                      {task.title}
                    </span>
                    <button
                      onClick={() => setTasks(tasks.filter((t) => t.id !== task.id))}
                      className="opacity-50 hover:opacity-100 cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                ))}
              </div>
            </section>

            <section className="glass-panel rounded-3xl p-6 space-y-4">
              <h2 className="text-lg font-semibold">Заметки</h2>
              <input
                value={noteTitle}
                onChange={(e) => setNoteTitle(e.target.value)}
                placeholder="Заголовок"
                className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none"
              />
              <textarea
                value={noteBody}
                onChange={(e) => setNoteBody(e.target.value)}
                rows={3}
                placeholder="Текст заметки…"
                className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none resize-none"
              />
              <button
                onClick={() => {
                  if (!noteTitle.trim() && !noteBody.trim()) return;
                  setNotes([
                    {
                      id: `n_${Date.now()}`,
                      title: noteTitle.trim() || 'Заметка',
                      body: noteBody.trim(),
                      updatedAt: 'Сейчас',
                    },
                    ...notes,
                  ]);
                  setNoteTitle('');
                  setNoteBody('');
                }}
                className="w-full py-2.5 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-sm font-medium cursor-pointer"
              >
                Сохранить заметку
              </button>
              <div className="space-y-2.5 pt-2">
                {notes.map((n) => (
                  <div key={n.id} className="p-3.5 rounded-2xl bg-black/[0.03] dark:bg-white/[0.04] space-y-1">
                    <div className="flex items-start justify-between gap-2">
                      <p className="text-sm font-medium">{n.title}</p>
                      <button
                        onClick={() => setNotes(notes.filter((x) => x.id !== n.id))}
                        className="opacity-50 hover:opacity-100 cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                    <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">{n.body}</p>
                  </div>
                ))}
              </div>
            </section>

            <section className="glass-panel rounded-3xl p-6 space-y-5">
              <h2 className="text-lg font-semibold">Таймер и речь</h2>
              <div className="text-center py-6 rounded-2xl bg-black/[0.03] dark:bg-white/[0.04]">
                <p className="text-5xl font-semibold font-mono tabular-nums tracking-tight">
                  {formatTimer(timerSeconds)}
                </p>
                <div className="flex items-center justify-center gap-2 mt-5">
                  {[5, 15, 25].map((mins) => (
                    <button
                      key={mins}
                      onClick={() => {
                        setTimerSeconds(mins * 60);
                        setTimerRunning(true);
                        setTimerNotice(null);
                      }}
                      className="px-3.5 py-2 rounded-xl text-xs font-medium bg-black/[0.06] dark:bg-white/[0.08] hover:opacity-80 cursor-pointer"
                    >
                      {mins} мин
                    </button>
                  ))}
                  {timerRunning && (
                    <button
                      onClick={() => setTimerRunning(false)}
                      className="px-3.5 py-2 rounded-xl text-xs font-medium bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 cursor-pointer"
                    >
                      Пауза
                    </button>
                  )}
                </div>
              </div>

              <div className="space-y-3 pt-2 border-t border-black/8 dark:border-white/10 text-sm">
                <label className="flex items-center justify-between cursor-pointer">
                  <span>Озвучивание ответов (TTS)</span>
                  <input type="checkbox" checked={ttsEnabled} onChange={(e) => setTtsEnabled(e.target.checked)} className="accent-[#6b7752] w-4 h-4" />
                </label>
                <label className="flex items-center justify-between cursor-pointer">
                  <span>Микрофон (только по нажатию)</span>
                  <input type="checkbox" checked={micEnabled} onChange={(e) => setMicEnabled(e.target.checked)} className="accent-[#6b7752] w-4 h-4" />
                </label>
                <div className="space-y-1">
                  <div className="flex justify-between text-xs text-neutral-500 dark:text-neutral-400">
                    <span>Скорость речи</span>
                    <span className="tabular-nums">{speechRate.toFixed(2)}x</span>
                  </div>
                  <input
                    type="range"
                    min="0.6"
                    max="1.6"
                    step="0.05"
                    value={speechRate}
                    onChange={(e) => setSpeechRate(parseFloat(e.target.value))}
                    className="w-full accent-[#6b7752]"
                  />
                </div>
              </div>
            </section>
          </div>
        )}

        {/* TAB 3: MEMORY */}
        {activeTab === 'memory' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            <section className="lg:col-span-5 glass-panel rounded-3xl p-6 space-y-4">
              <div className="flex items-center justify-between gap-2">
                <h2 className="text-xl font-semibold">Управление памятью</h2>
                <button
                  onClick={exportMemoryJson}
                  className="px-3.5 py-2 rounded-xl text-xs font-medium bg-black/[0.06] dark:bg-white/[0.08] hover:opacity-80 cursor-pointer whitespace-nowrap"
                >
                  Экспорт JSON
                </button>
              </div>
              <label className="flex items-center justify-between gap-4 p-3.5 rounded-2xl bg-black/[0.03] dark:bg-white/[0.04] text-sm cursor-pointer">
                <span>Разрешить передавать отмеченные факты ИИ-провайдеру</span>
                <input
                  type="checkbox"
                  checked={shareMemoryWithAi}
                  onChange={(e) => setShareMemoryWithAi(e.target.checked)}
                  className="accent-[#6b7752] w-4 h-4 shrink-0"
                />
              </label>

              <div className="space-y-3 pt-2">
                <select
                  value={memCat}
                  onChange={(e) => setMemCat(e.target.value as MemoryItem['category'])}
                  className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                >
                  <option value="Предпочтения">Предпочтения</option>
                  <option value="О пользователе">О пользователе</option>
                  <option value="Инструкции ИИ">Инструкции ИИ</option>
                  <option value="Характер Koto">Характер Koto</option>
                </select>
                <input
                  value={memKey}
                  onChange={(e) => setMemKey(e.target.value)}
                  placeholder="Тема или ключ"
                  className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                />
                <input
                  value={memVal}
                  onChange={(e) => setMemVal(e.target.value)}
                  placeholder="Значение"
                  className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                />
                <button
                  onClick={() => {
                    if (!memKey.trim() || !memVal.trim()) return;
                    setMemory([
                      { id: `m_${Date.now()}`, category: memCat, key: memKey.trim(), value: memVal.trim(), enabledForAi: true },
                      ...memory,
                    ]);
                    setMemKey('');
                    setMemVal('');
                  }}
                  className="w-full py-2.5 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-sm font-medium cursor-pointer"
                >
                  Добавить в память
                </button>
              </div>
            </section>

            <section className="lg:col-span-7 glass-panel rounded-3xl p-6 space-y-3">
              <h3 className="text-base font-semibold">Локальные записи ({memory.length})</h3>
              {memory.map((item) => (
                <div
                  key={item.id}
                  className="flex items-start gap-3.5 p-4 rounded-2xl bg-black/[0.03] dark:bg-white/[0.04]"
                >
                  <input
                    type="checkbox"
                    checked={item.enabledForAi}
                    onChange={() =>
                      setMemory(memory.map((m) => (m.id === item.id ? { ...m, enabledForAi: !m.enabledForAi } : m)))
                    }
                    className="mt-1 accent-[#6b7752] w-4 h-4 shrink-0"
                  />
                  <div className="flex-1 min-w-0">
                    <p className="text-xs text-neutral-500 dark:text-neutral-400">
                      {item.key} · {item.category}
                    </p>
                    <p className="text-sm mt-0.5">{item.value}</p>
                  </div>
                  <button
                    onClick={() => setConfirmDeleteMemory(item)}
                    className="opacity-55 hover:opacity-100 cursor-pointer"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </section>
          </div>
        )}

        {/* TAB 4: AI PROVIDERS & OVERLAY SETTINGS */}
        {activeTab === 'providers' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            <section className="lg:col-span-8 glass-panel rounded-3xl p-6 space-y-5">
              <div>
                <h2 className="text-xl font-semibold">Подключение ИИ-провайдеров</h2>
                <p className="text-sm text-neutral-600 dark:text-neutral-400 mt-1">
                  В Android-приложении ключи шифруются через Android Keystore (AES-256-GCM). В браузерном превью ключ хранится только в оперативной памяти текущей вкладки.
                </p>
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-5 gap-2">
                {AI_PROVIDERS.map((p) => (
                  <button
                    key={p.id}
                    onClick={() => handleSelectProvider(p.id)}
                    className={`px-3 py-2.5 rounded-xl text-xs font-medium text-left transition-colors cursor-pointer truncate ${
                      selectedProviderId === p.id
                        ? 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                        : 'bg-black/[0.04] dark:bg-white/[0.06] text-neutral-700 dark:text-neutral-300 hover:bg-black/[0.08] dark:hover:bg-white/[0.11]'
                    }`}
                  >
                    {p.name}
                  </button>
                ))}
              </div>

              <div className="space-y-3 pt-2 border-t border-black/8 dark:border-white/10">
                <div className="flex items-center justify-between text-xs text-neutral-500 dark:text-neutral-400">
                  <span>Формат: {activeProvider.apiFormat}</span>
                  <a
                    href={activeProvider.docsUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="inline-flex items-center gap-1 hover:text-neutral-900 dark:hover:text-white"
                  >
                    Документация <ExternalLink className="w-3 h-3" />
                  </a>
                </div>
                <input
                  type="password"
                  value={sessionApiKey}
                  onChange={(e) => setSessionApiKey(e.target.value)}
                  placeholder={`API-ключ для ${activeProvider.name} (опционально для теста в браузере)`}
                  className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                />
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <input
                    type="text"
                    value={customBaseUrl}
                    disabled={!activeProvider.customBaseUrl}
                    onChange={(e) => setCustomBaseUrl(e.target.value)}
                    placeholder="Base URL"
                    className="w-full px-3.5 py-2.5 rounded-xl text-xs font-mono bg-black/[0.04] dark:bg-white/[0.06] disabled:opacity-55 outline-none"
                  />
                  <input
                    type="text"
                    value={customModel}
                    onChange={(e) => setCustomModel(e.target.value)}
                    placeholder="Модель"
                    className="w-full px-3.5 py-2.5 rounded-xl text-xs font-mono bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                  />
                </div>
              </div>
            </section>

            <section className="lg:col-span-4 glass-panel rounded-3xl p-6 space-y-4">
              <h3 className="text-lg font-semibold">Плавающий маскот</h3>
              <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">
                В Android используется официальный механизм WindowManager overlay поверх окон. Здесь можно протестировать поведение прямо поверх страницы.
              </p>
              <button
                onClick={() => setFloatingMode((v) => !v)}
                className="w-full py-2.5 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-sm font-medium cursor-pointer"
              >
                {floatingMode ? 'Скрыть плавающего Koto' : 'Показать плавающего Koto'}
              </button>
              <div className="space-y-1.5">
                <div className="flex justify-between text-xs text-neutral-500 dark:text-neutral-400">
                  <span>Размер</span>
                  <span className="tabular-nums">{overlaySize} px</span>
                </div>
                <input
                  type="range"
                  min="88"
                  max="192"
                  value={overlaySize}
                  onChange={(e) => setOverlaySize(parseInt(e.target.value, 10))}
                  className="w-full accent-[#6b7752]"
                />
              </div>
              <div className="space-y-1.5">
                <div className="flex justify-between text-xs text-neutral-500 dark:text-neutral-400">
                  <span>Прозрачность</span>
                  <span className="tabular-nums">{Math.round(overlayOpacity * 100)}%</span>
                </div>
                <input
                  type="range"
                  min="0.4"
                  max="1"
                  step="0.02"
                  value={overlayOpacity}
                  onChange={(e) => setOverlayOpacity(parseFloat(e.target.value))}
                  className="w-full accent-[#6b7752]"
                />
              </div>
              <label className="flex items-center justify-between text-sm cursor-pointer">
                <span>Прикрепление к краям экрана</span>
                <input
                  type="checkbox"
                  checked={snapToEdge}
                  onChange={(e) => setSnapToEdge(e.target.checked)}
                  className="accent-[#6b7752] w-4 h-4"
                />
              </label>
            </section>
          </div>
        )}

        {/* TAB 5: ANDROID STUDIO PROJECT & GITHUB ZIP */}
        {activeTab === 'project' && <AndroidProjectExplorer />}
      </main>

      {/* Mobile Bottom Nav (compact thumb ergonomics <= 15% viewport height) */}
      <nav className="md:hidden fixed bottom-0 left-0 right-0 z-30 h-14 border-t border-black/8 dark:border-white/10 backdrop-blur-xl bg-white/85 dark:bg-[#14171b]/88 grid grid-cols-5 items-center">
        {navItems.map((item) => (
          <button
            key={item.id}
            onClick={() => setActiveTab(item.id)}
            className={`text-[11px] font-medium h-full flex items-center justify-center whitespace-nowrap truncate px-1 cursor-pointer ${
              activeTab === item.id
                ? 'text-neutral-900 dark:text-white underline underline-offset-4 decoration-[#7b8862]'
                : 'text-neutral-500 dark:text-neutral-400'
            }`}
          >
            {item.label}
          </button>
        ))}
      </nav>

      {/* Floating Mascot Preview Overlay */}
      {floatingMode && (
        <div
          onPointerDown={onOverlayPointerDown}
          onPointerMove={onOverlayPointerMove}
          onPointerUp={onOverlayPointerUp}
          style={{
            left: overlayPos.x,
            top: overlayPos.y,
            width: overlaySize,
            height: overlaySize,
          }}
          className="fixed z-40 cursor-grab active:cursor-grabbing touch-none"
        >
          <KotoMascotStage
            state={mascotState}
            isSpeaking={isSpeaking}
            size={overlaySize}
            opacity={overlayOpacity}
            interactive={false}
            onTap={() => {
              setActiveTab('companion');
              flashMascot('joy', 1200);
            }}
            onPet={() => flashMascot('purr', 1200)}
          />
        </div>
      )}

      {/* Explicit Confirmation Modal for destructive memory delete */}
      {confirmDeleteMemory && (
        <div className="fixed inset-0 z-50 bg-black/45 backdrop-blur-sm flex items-center justify-center p-4">
          <div className="glass-panel rounded-3xl max-w-md w-full p-6 space-y-4">
            <h3 className="text-lg font-semibold">Удалить запись памяти?</h3>
            <p className="text-sm text-neutral-600 dark:text-neutral-400">
              Запись «{confirmDeleteMemory.key}» будет безвозвратно удалена из локального хранилища.
            </p>
            <div className="flex justify-end gap-2 pt-2">
              <button
                onClick={() => setConfirmDeleteMemory(null)}
                className="px-4 py-2 rounded-xl text-sm bg-black/[0.06] dark:bg-white/[0.08] cursor-pointer"
              >
                Отмена
              </button>
              <button
                onClick={() => {
                  setMemory(memory.filter((m) => m.id !== confirmDeleteMemory.id));
                  setConfirmDeleteMemory(null);
                }}
                className="px-4 py-2 rounded-xl text-sm bg-red-600 text-white cursor-pointer"
              >
                Удалить
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
