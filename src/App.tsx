/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Check,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Cpu,
  Download,
  ExternalLink,
  FolderGit2,
  Home,
  LayoutGrid,
  MessageCircle,
  Mic,
  MicOff,
  Moon,
  Plus,
  Send,
  SlidersHorizontal,
  Sparkles,
  Sun,
  Trash2,
  Undo2,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { KotoMascotStage } from './components/KotoMascotStage';
import { AndroidProjectExplorer } from './components/AndroidProjectExplorer';
import { WidgetStudio } from './components/WidgetStudio';
import { LocalAiWorkspaceOverview } from './components/LocalAiWorkspaceOverview';
import {
  DesktopPetOverlay,
  type AgentStepPreview,
} from './components/DesktopPetOverlay';
import { AI_PROVIDERS, MASCOT_STATES, type MascotStateId } from './data/kotoConfig';

type TabId = 'home' | 'chat' | 'providers' | 'workspace' | 'local' | 'project';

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

interface AgentRunRecord {
  id: string;
  goal: string;
  summary: string;
  timestamp: string;
  undo?: { kind: 'note' | 'task'; targetId: string };
  undone?: boolean;
}

type ChatMsgKind = 'chat' | 'error' | 'system_notice' | 'agent_report';

interface ChatMsg {
  id: string;
  role: 'user' | 'assistant';
  text: string;
  provider?: string;
  kind?: ChatMsgKind;
}

function buildValidatedRequestHistory(
  uiMessages: ChatMsg[],
  currentPrompt: string,
  maxTurns = 18
): Array<{ role: 'user' | 'assistant'; text: string }> {
  const cleaned: Array<{ role: 'user' | 'assistant'; text: string }> = [];
  for (const m of [...uiMessages, { id: 'current', role: 'user' as const, text: currentPrompt, kind: 'chat' as const }]) {
    if ((m.kind ?? 'chat') !== 'chat') continue;
    const text = m.text.trim();
    if (!text) continue;
    const prev = cleaned[cleaned.length - 1];
    if (prev && prev.role === m.role && prev.text === text) continue;
    cleaned.push({ role: m.role, text });
  }
  const windowed = cleaned.length > maxTurns ? cleaned.slice(-maxTurns) : cleaned;
  const merged: Array<{ role: 'user' | 'assistant'; text: string }> = [];
  for (const m of windowed) {
    const prev = merged[merged.length - 1];
    if (prev && prev.role === m.role) {
      prev.text = `${prev.text}\n\n${m.text}`;
    } else {
      merged.push({ ...m });
    }
  }
  const firstUser = merged.findIndex((m) => m.role === 'user');
  const trimmed = firstUser === -1 ? [] : merged.slice(firstUser);
  while (trimmed.length > 0 && trimmed[trimmed.length - 1].role !== 'user') {
    trimmed.pop();
  }
  return trimmed;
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
    title: 'Сборка APK в GitHub Actions',
    body: 'Загрузите все файлы из ZIP в корень репозитория (включая .github/workflows/) и запустите Build Debug APK.',
    updatedAt: 'Сегодня',
  },
];

const DEFAULT_TASKS: TaskItem[] = [
  { id: 't1', title: 'Попробовать экранного питомца на рабочем столе', done: false },
  { id: 't2', title: 'Скачать обновлённый Android ZIP', done: false },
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
    key: 'Стиль ответов',
    value: 'Спокойный, ясный и бережный, без лишнего шума',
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

  const [activeTab, setActiveTab] = useState<TabId>('home');
  const [workspaceView, setWorkspaceView] = useState<'widgets' | 'tasks'>('widgets');
  const [selectedProviderId, setSelectedProviderId] = useState<string>('gemini');
  const [providerDetailOpen, setProviderDetailOpen] = useState<boolean>(false);
  const [advancedOpen, setAdvancedOpen] = useState<boolean>(false);

  const [mascotState, setMascotState] = useState<MascotStateId>('idle');
  const [isSpeaking, setIsSpeaking] = useState(false);
  const [isListening, setIsListening] = useState(false);
  const [ttsEnabled, setTtsEnabled] = useState(true);
  const [micEnabled, setMicEnabled] = useState(true);

  // Desktop Pet Overlay state
  const [overlayVisible, setOverlayVisible] = useState(false);
  const [autonomousWalk, setAutonomousWalk] = useState(true);

  // Per-provider browser-session configuration (in-memory only for keys)
  const [apiKeys, setApiKeys] = useState<Record<string, string>>({});
  const [baseUrls, setBaseUrls] = useState<Record<string, string>>(() =>
    Object.fromEntries(AI_PROVIDERS.map((p) => [p.id, p.baseUrl]))
  );
  const [models, setModels] = useState<Record<string, string>>(() =>
    Object.fromEntries(AI_PROVIDERS.map((p) => [p.id, p.defaultModel]))
  );
  const [temperature, setTemperature] = useState(0.6);
  const [maxTokens, setMaxTokens] = useState(1024);
  const [topP, setTopP] = useState(0.95);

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
  const [agentRuns, setAgentRuns] = useState<AgentRunRecord[]>([]);
  const [shareMemoryWithAi, setShareMemoryWithAi] = useState(false);
  const [confirmDeleteMemory, setConfirmDeleteMemory] = useState<MemoryItem | null>(null);

  // Timer
  const [timerSeconds, setTimerSeconds] = useState(0);
  const [timerRunning, setTimerRunning] = useState(false);
  const [timerNotice, setTimerNotice] = useState<string | null>(null);

  // Chat & Antigravity-style Agent state
  const [chatInput, setChatInput] = useState('');
  const [chatBusy, setChatBusy] = useState(false);
  const [agentSteps, setAgentSteps] = useState<AgentStepPreview[]>([]);
  const [agentProgress, setAgentProgress] = useState<number | null>(null);
  const pendingConfirmRef = useRef<((approved: boolean) => void) | null>(null);
  const cancelAgentRef = useRef(false);

  const [messages, setMessages] = useState<ChatMsg[]>([
    {
      id: 'welcome',
      role: 'assistant',
      text: 'Привет, я Koto. Запустите меня на рабочем столе, погладьте или попросите создать задачу, заметку или таймер — я покажу план действий по шагам.',
      provider: 'Koto',
      kind: 'system_notice',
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
  const chatEndRef = useRef<HTMLDivElement>(null);

  const activeProvider = AI_PROVIDERS.find((p) => p.id === selectedProviderId) ?? AI_PROVIDERS[1];

  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark);
    try {
      localStorage.setItem('koto_theme', dark ? 'dark' : 'light');
    } catch {
      // ignore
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
          flashMascot('surprise', 2000);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => window.clearInterval(id);
  }, [timerRunning]);

  useEffect(() => {
    if (activeTab === 'chat') {
      chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages, agentSteps, activeTab]);

  const flashMascot = useCallback((next: MascotStateId, durationMs?: number) => {
    if (resetTimerRef.current) {
      window.clearTimeout(resetTimerRef.current);
      resetTimerRef.current = null;
    }
    setMascotState(next);
    if (durationMs && durationMs > 0) {
      resetTimerRef.current = window.setTimeout(() => {
        setMascotState('idle');
      }, durationMs);
    }
  }, []);

  const speakText = (text: string) => {
    if (!ttsEnabled || typeof window === 'undefined' || !('speechSynthesis' in window)) return;
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(text.replace(/[*_`#]/g, ''));
    utter.lang = 'ru-RU';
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
          text: 'В этом браузере недоступно распознавание речи. В Android-приложении используется системный SpeechRecognizer.',
          provider: 'Koto',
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

  const undoAgentRun = (runId?: string) => {
    const target = runId ? agentRuns.find((r) => r.id === runId) : agentRuns.find((r) => r.undo && !r.undone);
    if (!target || !target.undo || target.undone) return;
    if (target.undo.kind === 'task') {
      setTasks((prev) => prev.filter((t) => t.id !== target.undo?.targetId));
    } else if (target.undo.kind === 'note') {
      setNotes((prev) => prev.filter((n) => n.id !== target.undo?.targetId));
    }
    setAgentRuns((prev) => prev.map((r) => (r.id === target.id ? { ...r, undone: true } : r)));
    setMessages((prev) => [
      ...prev,
      { id: `u_${Date.now()}`, role: 'assistant', text: `Отменил действие: «${target.summary}».`, provider: 'Koto' },
    ]);
    flashMascot('curious', 1300);
  };

  const stopAgent = () => {
    cancelAgentRef.current = true;
    pendingConfirmRef.current?.(false);
    pendingConfirmRef.current = null;
    setChatBusy(false);
    setAgentProgress(null);
    flashMascot('idle');
  };

  const approveStep = () => {
    pendingConfirmRef.current?.(true);
    pendingConfirmRef.current = null;
  };

  const declineStep = () => {
    pendingConfirmRef.current?.(false);
    pendingConfirmRef.current = null;
  };

  const waitForConfirmation = () =>
    new Promise<boolean>((resolve) => {
      pendingConfirmRef.current = resolve;
    });

  const runLocalAgentPlan = async (prompt: string) => {
    const lower = prompt.toLowerCase();
    const planned: AgentStepPreview[] = [];

    if (lower.startsWith('задача') || lower.includes('добавь задачу') || lower.includes('список дел')) {
      planned.push({
        id: 's_task',
        title: 'Добавить задачу в список дел',
        toolName: 'create_task',
        status: 'pending',
      });
    }
    if (lower.startsWith('заметка') || lower.includes('создай заметку') || lower.includes('запиши заметку')) {
      planned.push({
        id: 's_note',
        title: 'Сохранить заметку',
        toolName: 'create_note',
        status: 'pending',
      });
    }
    if (lower.includes('таймер') || lower.includes('напомни через')) {
      planned.push({
        id: 's_timer',
        title: 'Запустить таймер',
        toolName: 'schedule_reminder',
        status: 'pending',
      });
    }
    if (lower.includes('удали') && (lower.includes('задач') || lower.includes('заметк') || lower.includes('файл'))) {
      planned.push({
        id: 's_del',
        title: 'Удаление данных (требуется подтверждение)',
        toolName: 'delete_item',
        status: 'pending',
        requiresConfirmation: true,
      });
    }

    if (planned.length === 0) return false;

    cancelAgentRef.current = false;
    setAgentSteps(planned);
    setAgentProgress(0.05);
    flashMascot('ear_wiggle');

    const summaries: string[] = [];
    let undoMeta: AgentRunRecord['undo'] = undefined;

    for (let i = 0; i < planned.length; i++) {
      if (cancelAgentRef.current) break;
      const step = planned[i];

      if (step.requiresConfirmation) {
        setAgentSteps((prev) => prev.map((s) => (s.id === step.id ? { ...s, status: 'confirm' } : s)));
        const ok = await waitForConfirmation();
        if (!ok || cancelAgentRef.current) {
          setAgentSteps((prev) => prev.map((s) => (s.id === step.id ? { ...s, status: 'failed' } : s)));
          summaries.push('удаление отменено пользователем');
          continue;
        }
      }

      setAgentSteps((prev) => prev.map((s) => (s.id === step.id ? { ...s, status: 'running' } : s)));
      await new Promise((r) => window.setTimeout(r, 420));
      if (cancelAgentRef.current) break;

      if (step.toolName === 'create_task') {
        const title = prompt.replace(/^(добавь задачу|задача[:\s]*)/i, '').trim() || 'Новая задача';
        const id = `t_${Date.now()}`;
        setTasks((prev) => [{ id, title, done: false }, ...prev]);
        undoMeta = { kind: 'task', targetId: id };
        summaries.push(`добавлена задача «${title}»`);
      } else if (step.toolName === 'create_note') {
        const body = prompt.replace(/^(создай заметку|запиши заметку|заметка[:\s]*)/i, '').trim() || prompt;
        const id = `n_${Date.now()}`;
        setNotes((prev) => [{ id, title: body.slice(0, 36), body, updatedAt: 'Сейчас' }, ...prev]);
        undoMeta = { kind: 'note', targetId: id };
        summaries.push(`сохранена заметка «${body.slice(0, 28)}»`);
      } else if (step.toolName === 'schedule_reminder') {
        const match = lower.match(/(\d+)/);
        const mins = match ? Math.max(1, Math.min(180, parseInt(match[1], 10))) : 5;
        setTimerSeconds(mins * 60);
        setTimerRunning(true);
        setTimerNotice(null);
        summaries.push(`запущен таймер на ${mins} мин.`);
      } else if (step.toolName === 'delete_item') {
        summaries.push('в веб-превью удаление файлов отключено (в Android работает через SAF)');
      }

      setAgentSteps((prev) => prev.map((s) => (s.id === step.id ? { ...s, status: 'done' } : s)));
      setAgentProgress((i + 1) / planned.length);
    }

    const runSummary = summaries.join(', ');
    if (runSummary) {
      setAgentRuns((prev) => [
        {
          id: `run_${Date.now()}`,
          goal: prompt,
          summary: runSummary,
          timestamp: new Date().toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' }),
          undo: undoMeta,
        },
        ...prev.slice(0, 19),
      ]);
      const reply = `Готово: ${runSummary}.`;
      setMessages((prev) => [
        ...prev,
        { id: `a_${Date.now()}`, role: 'assistant', text: reply, provider: 'Koto', kind: 'agent_report' },
      ]);
      speakText(reply);
      flashMascot('joy', 1600);
    }

    window.setTimeout(() => setAgentProgress(null), 900);
    return true;
  };

  const sendMessage = async () => {
    const prompt = chatInput.trim();
    if (!prompt || chatBusy) return;
    setChatInput('');
    setMessages((prev) => [...prev, { id: `u_${Date.now()}`, role: 'user', text: prompt }]);
    setChatBusy(true);

    const handledByAgent = await runLocalAgentPlan(prompt);
    if (handledByAgent) {
      setChatBusy(false);
      return;
    }

    setAgentSteps([]);
    setAgentProgress(null);
    flashMascot('thinking');

    const sessionKey = (apiKeys[activeProvider.id] ?? '').trim();
    const baseUrl = (baseUrls[activeProvider.id] ?? activeProvider.baseUrl).trim().replace(/\/+$/, '');
    const model = (models[activeProvider.id] ?? activeProvider.defaultModel).trim();

    if (sessionKey) {
      try {
        const requestHistory = buildValidatedRequestHistory(messages, prompt);
        if (requestHistory.length === 0 || requestHistory[requestHistory.length - 1].role !== 'user') {
          throw new Error('Некорректный порядок сообщений в запросе.');
        }

        const consented = shareMemoryWithAi
          ? memory.filter((m) => m.enabledForAi).map((m) => `${m.key}: ${m.value}`).join('; ')
          : '';
        const sysPrompt =
          'Ты — Koto, спокойный и дружелюбный ИИ-компаньон. Отвечай кратко и по делу на русском языке.' +
          (consented ? ` Контекст пользователя: ${consented}` : '');
        let answer = '';

        if (activeProvider.id === 'gemini') {
          const modelPath = model.startsWith('models/') ? model : `models/${model}`;
          const res = await fetch(`${baseUrl}/${modelPath}:generateContent?key=${encodeURIComponent(sessionKey)}`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
              systemInstruction: { parts: [{ text: sysPrompt }] },
              contents: requestHistory.map((m) => ({
                role: m.role === 'assistant' ? 'model' : 'user',
                parts: [{ text: m.text }],
              })),
              generationConfig: { temperature, maxOutputTokens: maxTokens, topP },
            }),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const data = await res.json();
          answer = (data?.candidates?.[0]?.content?.parts?.[0]?.text ?? '').trim();
        } else if (activeProvider.id === 'anthropic') {
          const res = await fetch(`${baseUrl}/messages`, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'x-api-key': sessionKey,
              'anthropic-version': '2023-06-01',
            },
            body: JSON.stringify({
              model,
              max_tokens: maxTokens,
              temperature,
              system: sysPrompt,
              messages: requestHistory.map((m) => ({ role: m.role, content: m.text })),
            }),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const data = await res.json();
          answer = (data?.content?.[0]?.text ?? '').trim();
        } else {
          const res = await fetch(`${baseUrl}/chat/completions`, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              Authorization: `Bearer ${sessionKey}`,
            },
            body: JSON.stringify({
              model,
              temperature,
              max_tokens: maxTokens,
              top_p: topP,
              messages: [
                { role: 'system', content: sysPrompt },
                ...requestHistory.map((m) => ({ role: m.role, content: m.text })),
              ],
            }),
          });
          if (!res.ok) throw new Error(`HTTP ${res.status}`);
          const data = await res.json();
          answer = (data?.choices?.[0]?.message?.content ?? '').trim();
        }

        if (answer) {
          setMessages((prev) => [
            ...prev,
            { id: `a_${Date.now()}`, role: 'assistant', text: answer, provider: activeProvider.name, kind: 'chat' },
          ]);
          speakText(answer);
          flashMascot('joy', 1500);
        } else {
          setMessages((prev) => [
            ...prev,
            { id: `a_${Date.now()}`, role: 'assistant', text: 'Провайдер вернул пустой ответ.', provider: activeProvider.name, kind: 'error' },
          ]);
          flashMascot('confused', 1500);
        }
      } catch (err) {
        const msg = `Ошибка обращения к ${activeProvider.name}: ${err instanceof Error ? err.message : 'проверьте ключ и CORS'}.`;
        setMessages((prev) => [...prev, { id: `a_${Date.now()}`, role: 'assistant', text: msg, provider: activeProvider.name, kind: 'error' }]);
        flashMascot('sad', 1800);
      } finally {
        setChatBusy(false);
      }
      return;
    }

    const offlineReply =
      `Понял! Чтобы Koto отвечал через ${activeProvider.name}, откройте «Провайдеры» и введите временный ключ сессии. ` +
      `Офлайн уже работают команды: «задача …», «заметка …», «таймер 10 мин» и «удали файл …» (с подтверждением).`;
    window.setTimeout(() => {
      setMessages((prev) => [...prev, { id: `a_${Date.now()}`, role: 'assistant', text: offlineReply, provider: 'Koto', kind: 'system_notice' }]);
      speakText(offlineReply);
      flashMascot('curious', 1500);
      setChatBusy(false);
    }, 320);
  };

  const exportMemoryJson = () => {
    const dump = JSON.stringify({ exportedAt: new Date().toISOString(), memory, notes, tasks, agentRuns }, null, 2);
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

  const navItems: Array<{ id: TabId; label: string; icon: React.ReactNode }> = [
    { id: 'home', label: 'Главная', icon: <Home className="w-4 h-4" /> },
    { id: 'chat', label: 'Чат', icon: <MessageCircle className="w-4 h-4" /> },
    { id: 'providers', label: 'Провайдеры', icon: <SlidersHorizontal className="w-4 h-4" /> },
    { id: 'workspace', label: 'Дела', icon: <Sparkles className="w-4 h-4" /> },
    { id: 'local', label: 'ИИ / IDE', icon: <Cpu className="w-4 h-4" /> },
    { id: 'project', label: 'Проект', icon: <FolderGit2 className="w-4 h-4" /> },
  ];

  const currentStatusLabel = MASCOT_STATES.find((s) => s.id === mascotState)?.label ?? 'Отдыхает';
  const hasUndoableRun = agentRuns.some((r) => r.undo && !r.undone);

  return (
    <div className="min-h-screen koto-canvas-bg text-neutral-900 dark:text-neutral-100 flex flex-col">
      {/* Strict 3-zone Top Bar Contract */}
      <header className="sticky top-0 z-30 border-b border-black/8 dark:border-white/10 backdrop-blur-xl bg-white/70 dark:bg-[#121519]/78">
        <div className="max-w-6xl mx-auto px-5 sm:px-8 h-16 flex items-center justify-between gap-8">
          <a
            href="#top"
            onClick={(e) => {
              e.preventDefault();
              setActiveTab('home');
            }}
            className="text-xl font-semibold tracking-tight text-neutral-900 dark:text-white whitespace-nowrap shrink-0"
          >
            Koto
          </a>

          <nav className="hidden md:flex items-center gap-7 text-sm font-medium text-neutral-600 dark:text-neutral-400">
            {navItems.map((item) => (
              <button
                key={item.id}
                onClick={() => {
                  setActiveTab(item.id);
                  if (item.id !== 'providers') setProviderDetailOpen(false);
                }}
                className={`py-1 whitespace-nowrap shrink-0 transition-colors cursor-pointer border-b ${
                  activeTab === item.id
                    ? 'text-neutral-900 dark:text-white border-[#66744e]'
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

      <main className="flex-1 max-w-6xl w-full mx-auto px-5 sm:px-8 py-6 pb-24 md:pb-12">
        {timerNotice && (
          <div className="mb-5 glass-panel rounded-2xl px-5 py-3 flex items-center justify-between text-sm">
            <span>{timerNotice}</span>
            <button onClick={() => setTimerNotice(null)} className="cursor-pointer opacity-70 hover:opacity-100">
              <X className="w-4 h-4" />
            </button>
          </div>
        )}

        {/* TAB 1: BORDERLESS OPEN HOME STAGE */}
        {activeTab === 'home' && (
          <div className="min-h-[calc(100vh-12rem)] flex flex-col items-center justify-center text-center py-6 space-y-6">
            <div className="space-y-2 max-w-xl">
              <h1 className="text-3xl sm:text-5xl font-semibold tracking-tight text-balance">
                Koto — живой компаньон на вашем экране
              </h1>
              <p className="text-sm sm:text-base text-neutral-600 dark:text-neutral-400">
                {currentStatusLabel} · {overlayVisible ? 'гуляет поверх интерфейса' : 'готов к запуску поверх экрана'} · {activeProvider.name}
              </p>
            </div>

            {/* Open, borderless hero mascot stage */}
            <div className="py-2">
              <KotoMascotStage
                state={mascotState}
                isSpeaking={isSpeaking}
                size={312}
                agentProgress={agentProgress}
                onTap={() => flashMascot(mascotState === 'sleep' ? 'wake' : 'joy', 1400)}
                onPet={() => flashMascot('purr', 1500)}
              />
            </div>

            {/* Single clear primary CTA */}
            <div className="flex flex-wrap items-center justify-center gap-3">
              <button
                onClick={() => {
                  const next = !overlayVisible;
                  setOverlayVisible(next);
                  flashMascot(next ? 'joy' : 'idle', 1200);
                }}
                className={`px-6 py-3 rounded-2xl text-sm font-medium transition-opacity hover:opacity-90 whitespace-nowrap shrink-0 cursor-pointer ${
                  overlayVisible
                    ? 'bg-[#66744e] text-white'
                    : 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                }`}
              >
                {overlayVisible ? 'Убрать с рабочего стола' : 'Запустить на рабочем столе'}
              </button>
              <button
                onClick={() => setActiveTab('chat')}
                className="px-5 py-3 rounded-2xl glass-panel text-sm font-medium hover:opacity-85 whitespace-nowrap shrink-0 cursor-pointer"
              >
                Открыть чат
              </button>
            </div>

            {/* Compact quiet quick actions */}
            <div className="flex flex-wrap items-center justify-center gap-2 pt-2">
              <button
                onClick={() => flashMascot('purr', 1800)}
                className="px-4 py-2 rounded-xl text-xs font-medium bg-black/[0.045] dark:bg-white/[0.06] hover:bg-black/[0.08] dark:hover:bg-white/[0.11] whitespace-nowrap shrink-0 cursor-pointer"
              >
                Погладить
              </button>
              <button
                onClick={() =>
                  flashMascot(
                    mascotState === 'sleep' ? 'wake' : 'sleep',
                    mascotState === 'sleep' ? 1200 : undefined
                  )
                }
                className="px-4 py-2 rounded-xl text-xs font-medium bg-black/[0.045] dark:bg-white/[0.06] hover:bg-black/[0.08] dark:hover:bg-white/[0.11] whitespace-nowrap shrink-0 cursor-pointer"
              >
                {mascotState === 'sleep' ? 'Разбудить' : 'Уложить спать'}
              </button>
              <button
                onClick={() => {
                  setWorkspaceView('widgets');
                  setActiveTab('workspace');
                }}
                className="px-4 py-2 rounded-xl text-xs font-medium bg-black/[0.045] dark:bg-white/[0.06] hover:bg-black/[0.08] dark:hover:bg-white/[0.11] inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 cursor-pointer"
              >
                <LayoutGrid className="w-3.5 h-3.5" />
                Виджеты Koto Glass
              </button>
              <button
                onClick={() => setDark((d) => !d)}
                aria-label="Переключить тему"
                className="px-4 py-2 rounded-xl text-xs font-medium bg-black/[0.045] dark:bg-white/[0.06] hover:bg-black/[0.08] dark:hover:bg-white/[0.11] inline-flex items-center gap-1.5 whitespace-nowrap shrink-0 cursor-pointer"
              >
                {dark ? <Sun className="w-3.5 h-3.5" /> : <Moon className="w-3.5 h-3.5" />}
                {dark ? 'Светлая' : 'Тёмная'}
              </button>
            </div>

            <p className="text-xs text-neutral-500 dark:text-neutral-400 pt-2">
              В режиме питомца: клик — плавающий чат · перетаскивание — перемещение · правый клик или долгое нажатие — меню
            </p>
          </div>
        )}

        {/* TAB 2: CHAT + LIVE AGENT PLAN */}
        {activeTab === 'chat' && (
          <div className="max-w-4xl mx-auto glass-panel rounded-3xl flex flex-col min-h-[calc(100vh-11rem)] overflow-hidden">
            <div className="px-5 py-3.5 border-b border-black/8 dark:border-white/10 flex items-center justify-between gap-4">
              <div className="flex items-center gap-3 min-w-0">
                <img src="/koto/koto_icon.png" alt="Koto" className="w-9 h-9 rounded-full shrink-0" />
                <div className="min-w-0">
                  <h2 className="text-sm font-semibold truncate">Диалог с Koto</h2>
                  <p className="text-xs text-neutral-500 dark:text-neutral-400 truncate">
                    {activeProvider.name} · {apiKeys[activeProvider.id] ? 'ключ сессии активен' : 'офлайн-команды и агент'}
                  </p>
                </div>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  onClick={() => setOverlayVisible((v) => !v)}
                  className="px-3 py-1.5 rounded-xl text-xs font-medium bg-black/[0.05] dark:bg-white/[0.08] whitespace-nowrap shrink-0 cursor-pointer"
                >
                  {overlayVisible ? 'Скрыть питомца' : 'Поверх экрана'}
                </button>
                <button
                  onClick={() => setTtsEnabled((v) => !v)}
                  aria-label="Озвучка ответов"
                  className="w-9 h-9 rounded-xl bg-black/[0.05] dark:bg-white/[0.08] flex items-center justify-center cursor-pointer"
                >
                  {ttsEnabled ? <Volume2 className="w-4 h-4" /> : <VolumeX className="w-4 h-4 opacity-50" />}
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto px-5 py-5 space-y-4">
              {messages.map((msg) => {
                const isUser = msg.role === 'user';
                return (
                  <div key={msg.id} className={`flex ${isUser ? 'justify-end' : 'justify-start'}`}>
                    <div
                      className={`max-w-[82%] rounded-2xl px-4 py-3 text-sm leading-relaxed ${
                        isUser
                          ? 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                          : 'bg-black/[0.04] dark:bg-white/[0.06]'
                      }`}
                    >
                      <p className="whitespace-pre-wrap">{msg.text}</p>
                    </div>
                  </div>
                );
              })}

              {agentSteps.length > 0 && (
                <div className="rounded-2xl p-4 bg-black/[0.035] dark:bg-white/[0.05] border border-black/6 dark:border-white/8 space-y-2.5">
                  <div className="flex items-center justify-between text-xs font-medium">
                    <span>План агента</span>
                    {chatBusy ? (
                      <button onClick={stopAgent} className="text-neutral-600 dark:text-neutral-300 underline cursor-pointer">
                        Остановить
                      </button>
                    ) : hasUndoableRun ? (
                      <button
                        onClick={() => undoAgentRun()}
                        className="inline-flex items-center gap-1 text-[#66744e] dark:text-[#9baa82] underline cursor-pointer"
                      >
                        <Undo2 className="w-3.5 h-3.5" /> Отменить последнее
                      </button>
                    ) : null}
                  </div>
                  {agentProgress !== null && (
                    <div className="h-1.5 w-full rounded-full bg-black/8 dark:bg-white/10 overflow-hidden">
                      <div
                        className="h-full bg-[#66744e] dark:bg-[#9baa82] transition-all duration-300"
                        style={{ width: `${Math.round(agentProgress * 100)}%` }}
                      />
                    </div>
                  )}
                  <div className="space-y-2">
                    {agentSteps.map((s) => (
                      <div key={s.id} className="text-xs space-y-1.5">
                        <div className="flex items-center justify-between gap-3">
                          <span className="text-neutral-800 dark:text-neutral-200">{s.title}</span>
                          <span className="text-neutral-500 dark:text-neutral-400 shrink-0">
                            {s.status === 'done'
                              ? 'Готово'
                              : s.status === 'running'
                                ? 'Выполняется'
                                : s.status === 'confirm'
                                  ? 'Подтвердите'
                                  : s.status === 'failed'
                                    ? 'Отменено'
                                    : 'В очереди'}
                          </span>
                        </div>
                        {s.status === 'confirm' && (
                          <div className="flex items-center gap-2">
                            <button
                              onClick={approveStep}
                              className="px-3 py-1.5 rounded-lg bg-[#66744e] text-white inline-flex items-center gap-1 cursor-pointer"
                            >
                              <Check className="w-3.5 h-3.5" /> Подтвердить
                            </button>
                            <button
                              onClick={declineStep}
                              className="px-3 py-1.5 rounded-lg bg-black/8 dark:bg-white/10 cursor-pointer"
                            >
                              Отклонить
                            </button>
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              )}
              <div ref={chatEndRef} />
            </div>

            <div className="p-4 border-t border-black/8 dark:border-white/10 space-y-3">
              <div className="flex flex-wrap gap-2">
                <button
                  onClick={() => setChatInput('Задача подготовить план на неделю')}
                  className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 whitespace-nowrap shrink-0 cursor-pointer"
                >
                  Создать задачу
                </button>
                <button
                  onClick={() => setChatInput('Заметка идея для проекта')}
                  className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 whitespace-nowrap shrink-0 cursor-pointer"
                >
                  Создать заметку
                </button>
                <button
                  onClick={() => setChatInput('Поставь таймер 10 мин')}
                  className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 whitespace-nowrap shrink-0 cursor-pointer"
                >
                  Таймер 10 мин
                </button>
                <button
                  onClick={() => setChatInput('Удали старый файл')}
                  className="px-3 py-1.5 rounded-lg text-xs bg-black/[0.04] dark:bg-white/[0.06] hover:opacity-80 whitespace-nowrap shrink-0 cursor-pointer"
                >
                  Тест подтверждения
                </button>
              </div>
              <div className="flex items-center gap-2">
                <button
                  onClick={toggleListening}
                  aria-label="Голосовой ввод"
                  className={`w-11 h-11 rounded-xl flex items-center justify-center shrink-0 cursor-pointer ${
                    isListening ? 'bg-[#66744e] text-white' : 'bg-black/[0.05] dark:bg-white/[0.07]'
                  }`}
                >
                  {isListening ? <MicOff className="w-4 h-4" /> : <Mic className="w-4 h-4" />}
                </button>
                <input
                  type="text"
                  value={chatInput}
                  onChange={(e) => setChatInput(e.target.value)}
                  onKeyDown={(e) => e.key === 'Enter' && sendMessage()}
                  placeholder="Напишите сообщение или поручение…"
                  className="flex-1 h-11 px-4 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] placeholder:text-neutral-500 outline-none focus:ring-2 focus:ring-[#66744e]/50"
                />
                <button
                  onClick={sendMessage}
                  disabled={chatBusy}
                  aria-label="Отправить"
                  className="h-11 px-4 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 flex items-center justify-center shrink-0 disabled:opacity-50 cursor-pointer"
                >
                  <Send className="w-4 h-4" />
                </button>
              </div>
            </div>
          </div>
        )}

        {/* TAB 3: VERTICAL AI PROVIDERS CATALOG -> DETAIL SCREEN */}
        {activeTab === 'providers' && !providerDetailOpen && (
          <div className="max-w-3xl mx-auto space-y-6">
            <div className="space-y-1">
              <h2 className="text-2xl font-semibold tracking-tight">Каталог ИИ-провайдеров</h2>
              <p className="text-sm text-neutral-600 dark:text-neutral-400">
                На Android ключи шифруются аппаратным Android Keystore (AES-256-GCM). В браузере ключ хранится только до закрытия вкладки.
              </p>
            </div>

            <div className="glass-panel rounded-3xl divide-y divide-black/7 dark:divide-white/8 overflow-hidden">
              {AI_PROVIDERS.map((p) => {
                const isActive = p.id === selectedProviderId;
                const hasKey = Boolean((apiKeys[p.id] ?? '').trim());
                return (
                  <button
                    key={p.id}
                    onClick={() => {
                      setSelectedProviderId(p.id);
                      setProviderDetailOpen(true);
                    }}
                    className="w-full px-5 py-4 flex items-center gap-4 text-left hover:bg-black/[0.025] dark:hover:bg-white/[0.04] transition-colors cursor-pointer"
                  >
                    <div
                      className={`w-10 h-10 rounded-xl flex items-center justify-center text-xs font-mono font-medium shrink-0 ${
                        isActive
                          ? 'bg-[#66744e] text-white'
                          : 'bg-black/[0.05] dark:bg-white/[0.08] text-neutral-700 dark:text-neutral-200'
                      }`}
                    >
                      {p.shortCode}
                    </div>
                    <div className="flex-1 min-w-0">
                      <p className="text-sm font-semibold truncate">{p.name}</p>
                      <p className="text-xs text-neutral-500 dark:text-neutral-400 truncate">
                        {models[p.id]} · {hasKey ? 'ключ задан' : isActive ? 'выбран' : p.apiFormat}
                      </p>
                    </div>
                    <ChevronRight className="w-4 h-4 text-neutral-400 shrink-0" />
                  </button>
                );
              })}
            </div>

            <div className="glass-panel rounded-3xl p-5 space-y-4">
              <h3 className="text-base font-semibold">Экранный питомец и голос</h3>
              <label className="flex items-center justify-between gap-4 text-sm cursor-pointer">
                <span>Самостоятельная прогулка по экрану</span>
                <input
                  type="checkbox"
                  checked={autonomousWalk}
                  onChange={(e) => setAutonomousWalk(e.target.checked)}
                  className="accent-[#66744e] w-4 h-4 shrink-0"
                />
              </label>
              <label className="flex items-center justify-between gap-4 text-sm cursor-pointer">
                <span>Озвучивание ответов (TTS)</span>
                <input
                  type="checkbox"
                  checked={ttsEnabled}
                  onChange={(e) => setTtsEnabled(e.target.checked)}
                  className="accent-[#66744e] w-4 h-4 shrink-0"
                />
              </label>
              <label className="flex items-center justify-between gap-4 text-sm cursor-pointer">
                <span>Разрешить микрофон по нажатию</span>
                <input
                  type="checkbox"
                  checked={micEnabled}
                  onChange={(e) => setMicEnabled(e.target.checked)}
                  className="accent-[#66744e] w-4 h-4 shrink-0"
                />
              </label>
            </div>
          </div>
        )}

        {activeTab === 'providers' && providerDetailOpen && (
          <div className="max-w-2xl mx-auto space-y-5">
            <button
              onClick={() => setProviderDetailOpen(false)}
              className="inline-flex items-center gap-2 text-sm text-neutral-600 dark:text-neutral-300 hover:text-neutral-900 dark:hover:text-white cursor-pointer"
            >
              <ArrowLeft className="w-4 h-4" />
              Назад к каталогу
            </button>

            <div className="glass-panel rounded-3xl p-6 space-y-5">
              <div className="flex items-center justify-between gap-4">
                <div className="flex items-center gap-3.5 min-w-0">
                  <div className="w-11 h-11 rounded-2xl bg-[#66744e] text-white flex items-center justify-center text-sm font-mono font-medium shrink-0">
                    {activeProvider.shortCode}
                  </div>
                  <div className="min-w-0">
                    <h2 className="text-xl font-semibold truncate">{activeProvider.name}</h2>
                    <p className="text-xs text-neutral-500 dark:text-neutral-400">{activeProvider.apiFormat}</p>
                  </div>
                </div>
                <a
                  href={activeProvider.docsUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 text-xs text-neutral-600 dark:text-neutral-300 hover:opacity-80 shrink-0"
                >
                  Документация <ExternalLink className="w-3.5 h-3.5" />
                </a>
              </div>

              <div className="space-y-3">
                <label className="block space-y-1.5">
                  <span className="text-xs font-medium text-neutral-600 dark:text-neutral-400">API-ключ (только для текущей сессии)</span>
                  <input
                    type="password"
                    value={apiKeys[activeProvider.id] ?? ''}
                    onChange={(e) => setApiKeys((prev) => ({ ...prev, [activeProvider.id]: e.target.value }))}
                    placeholder="sk-..."
                    className="w-full px-4 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none focus:ring-2 focus:ring-[#66744e]/50"
                  />
                </label>

                <label className="block space-y-1.5">
                  <span className="text-xs font-medium text-neutral-600 dark:text-neutral-400">Активная модель</span>
                  <input
                    type="text"
                    value={models[activeProvider.id] ?? activeProvider.defaultModel}
                    onChange={(e) => setModels((prev) => ({ ...prev, [activeProvider.id]: e.target.value }))}
                    className="w-full px-4 py-2.5 rounded-xl text-xs font-mono bg-black/[0.04] dark:bg-white/[0.06] outline-none focus:ring-2 focus:ring-[#66744e]/50"
                  />
                </label>
              </div>

              {/* Collapsible Advanced Parameters */}
              <div className="pt-2 border-t border-black/8 dark:border-white/10">
                <button
                  onClick={() => setAdvancedOpen((v) => !v)}
                  className="w-full py-2 flex items-center justify-between text-sm font-medium cursor-pointer"
                >
                  <span>Расширенные параметры</span>
                  {advancedOpen ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
                </button>
                {advancedOpen && (
                  <div className="pt-3 space-y-4">
                    <label className="block space-y-1.5">
                      <span className="text-xs text-neutral-500 dark:text-neutral-400">Base URL</span>
                      <input
                        type="text"
                        disabled={!activeProvider.customBaseUrl}
                        value={baseUrls[activeProvider.id] ?? activeProvider.baseUrl}
                        onChange={(e) => setBaseUrls((prev) => ({ ...prev, [activeProvider.id]: e.target.value }))}
                        className="w-full px-3.5 py-2 rounded-xl text-xs font-mono bg-black/[0.04] dark:bg-white/[0.06] disabled:opacity-55 outline-none"
                      />
                    </label>
                    <div className="space-y-1">
                      <div className="flex justify-between text-xs text-neutral-500 dark:text-neutral-400">
                        <span>Temperature</span>
                        <span className="tabular-nums">{temperature.toFixed(2)}</span>
                      </div>
                      <input
                        type="range"
                        min="0"
                        max="1.5"
                        step="0.05"
                        value={temperature}
                        onChange={(e) => setTemperature(parseFloat(e.target.value))}
                        className="w-full accent-[#66744e]"
                      />
                    </div>
                    <div className="space-y-1">
                      <div className="flex justify-between text-xs text-neutral-500 dark:text-neutral-400">
                        <span>Max Tokens</span>
                        <span className="tabular-nums">{maxTokens}</span>
                      </div>
                      <input
                        type="range"
                        min="256"
                        max="4096"
                        step="128"
                        value={maxTokens}
                        onChange={(e) => setMaxTokens(parseInt(e.target.value, 10))}
                        className="w-full accent-[#66744e]"
                      />
                    </div>
                    <div className="space-y-1">
                      <div className="flex justify-between text-xs text-neutral-500 dark:text-neutral-400">
                        <span>Top P</span>
                        <span className="tabular-nums">{topP.toFixed(2)}</span>
                      </div>
                      <input
                        type="range"
                        min="0.1"
                        max="1"
                        step="0.05"
                        value={topP}
                        onChange={(e) => setTopP(parseFloat(e.target.value))}
                        className="w-full accent-[#66744e]"
                      />
                    </div>
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* TAB 4: WORKSPACE (Koto Glass Widgets + Tasks, Notes, Timer, Memory, Agent History & Undo) */}
        {activeTab === 'workspace' && (
          <div className="space-y-6">
            <div className="inline-flex p-1 rounded-2xl bg-black/[0.05] dark:bg-white/[0.08]">
              <button
                type="button"
                onClick={() => setWorkspaceView('widgets')}
                className={`px-4 py-2 rounded-xl text-xs font-medium whitespace-nowrap transition-colors ${
                  workspaceView === 'widgets'
                    ? 'bg-white dark:bg-neutral-800 text-neutral-900 dark:text-neutral-100 shadow-sm'
                    : 'text-neutral-600 dark:text-neutral-400'
                }`}
              >
                Виджеты Koto Glass
              </button>
              <button
                type="button"
                onClick={() => setWorkspaceView('tasks')}
                className={`px-4 py-2 rounded-xl text-xs font-medium whitespace-nowrap transition-colors ${
                  workspaceView === 'tasks'
                    ? 'bg-white dark:bg-neutral-800 text-neutral-900 dark:text-neutral-100 shadow-sm'
                    : 'text-neutral-600 dark:text-neutral-400'
                }`}
              >
                Задачи, заметки и память
              </button>
            </div>

            {workspaceView === 'widgets' && (
              <WidgetStudio onNotify={(msg) => setTimerNotice(msg)} />
            )}

            {workspaceView === 'tasks' && (
              <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
                <section className="lg:col-span-6 glass-panel rounded-3xl p-6 space-y-4">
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
                  <div key={task.id} className="flex items-center gap-3 py-2.5 px-3 rounded-xl bg-black/[0.03] dark:bg-white/[0.04]">
                    <button
                      onClick={() => setTasks(tasks.map((t) => (t.id === task.id ? { ...t, done: !t.done } : t)))}
                      className={`w-5 h-5 rounded-md border flex items-center justify-center shrink-0 cursor-pointer ${
                        task.done ? 'bg-[#66744e] border-[#66744e] text-white' : 'border-neutral-400 dark:border-neutral-600'
                      }`}
                    >
                      {task.done && <Check className="w-3.5 h-3.5" />}
                    </button>
                    <span className={`flex-1 text-sm ${task.done ? 'line-through opacity-55' : ''}`}>{task.title}</span>
                    <button onClick={() => setTasks(tasks.filter((t) => t.id !== task.id))} className="opacity-50 hover:opacity-100 cursor-pointer">
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                ))}
              </div>
            </section>

            <section className="lg:col-span-6 glass-panel rounded-3xl p-6 space-y-4">
              <div className="flex items-center justify-between gap-2">
                <h2 className="text-lg font-semibold">Таймер</h2>
                <span className="text-2xl font-mono font-semibold tabular-nums">{formatTimer(timerSeconds)}</span>
              </div>
              <div className="flex flex-wrap gap-2">
                {[5, 15, 25].map((mins) => (
                  <button
                    key={mins}
                    onClick={() => {
                      setTimerSeconds(mins * 60);
                      setTimerRunning(true);
                      setTimerNotice(null);
                    }}
                    className="px-4 py-2 rounded-xl text-xs font-medium bg-black/[0.05] dark:bg-white/[0.08] cursor-pointer"
                  >
                    {mins} мин
                  </button>
                ))}
                {timerRunning && (
                  <button
                    onClick={() => setTimerRunning(false)}
                    className="px-4 py-2 rounded-xl text-xs font-medium bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 cursor-pointer"
                  >
                    Пауза
                  </button>
                )}
              </div>

              <div className="pt-3 border-t border-black/8 dark:border-white/10 space-y-2">
                <h3 className="text-sm font-semibold">История агента</h3>
                {agentRuns.length === 0 ? (
                  <p className="text-xs text-neutral-500 dark:text-neutral-400">
                    Запустите команду в чате («задача …», «заметка …»), чтобы увидеть историю и отмену действий.
                  </p>
                ) : (
                  agentRuns.slice(0, 5).map((run) => (
                    <div key={run.id} className="p-3 rounded-xl bg-black/[0.03] dark:bg-white/[0.04] flex items-center justify-between gap-3 text-xs">
                      <div className="min-w-0">
                        <p className={`truncate font-medium ${run.undone ? 'line-through opacity-55' : ''}`}>{run.summary}</p>
                        <p className="text-neutral-500 dark:text-neutral-400">{run.timestamp}</p>
                      </div>
                      {run.undo && !run.undone && (
                        <button
                          onClick={() => undoAgentRun(run.id)}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-black/[0.06] dark:bg-white/[0.08] shrink-0 cursor-pointer"
                        >
                          <Undo2 className="w-3 h-3" /> Отменить
                        </button>
                      )}
                    </div>
                  ))
                )}
              </div>
            </section>

            <section className="lg:col-span-6 glass-panel rounded-3xl p-6 space-y-4">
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
                rows={2}
                placeholder="Текст заметки…"
                className="w-full px-3.5 py-2.5 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] outline-none resize-none"
              />
              <button
                onClick={() => {
                  if (!noteTitle.trim() && !noteBody.trim()) return;
                  setNotes([{ id: `n_${Date.now()}`, title: noteTitle.trim() || 'Заметка', body: noteBody.trim(), updatedAt: 'Сейчас' }, ...notes]);
                  setNoteTitle('');
                  setNoteBody('');
                }}
                className="w-full py-2.5 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-sm font-medium cursor-pointer"
              >
                Сохранить заметку
              </button>
              <div className="space-y-2">
                {notes.map((n) => (
                  <div key={n.id} className="p-3.5 rounded-2xl bg-black/[0.03] dark:bg-white/[0.04] space-y-1">
                    <div className="flex items-start justify-between gap-2">
                      <p className="text-sm font-medium">{n.title}</p>
                      <button onClick={() => setNotes(notes.filter((x) => x.id !== n.id))} className="opacity-50 hover:opacity-100 cursor-pointer">
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                    <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">{n.body}</p>
                  </div>
                ))}
              </div>
            </section>

            <section className="lg:col-span-6 glass-panel rounded-3xl p-6 space-y-4">
              <div className="flex items-center justify-between gap-2">
                <h2 className="text-lg font-semibold">Память</h2>
                <button onClick={exportMemoryJson} className="px-3 py-1.5 rounded-xl text-xs bg-black/[0.05] dark:bg-white/[0.08] cursor-pointer">
                  Экспорт JSON
                </button>
              </div>
              <label className="flex items-center justify-between gap-3 text-xs cursor-pointer">
                <span>Передавать отмеченные факты провайдеру ИИ</span>
                <input
                  type="checkbox"
                  checked={shareMemoryWithAi}
                  onChange={(e) => setShareMemoryWithAi(e.target.checked)}
                  className="accent-[#66744e] w-4 h-4 shrink-0"
                />
              </label>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                <input
                  value={memKey}
                  onChange={(e) => setMemKey(e.target.value)}
                  placeholder="Ключ"
                  className="px-3 py-2 rounded-xl text-xs bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                />
                <input
                  value={memVal}
                  onChange={(e) => setMemVal(e.target.value)}
                  placeholder="Значение"
                  className="px-3 py-2 rounded-xl text-xs bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                />
              </div>
              <div className="flex gap-2">
                <select
                  value={memCat}
                  onChange={(e) => setMemCat(e.target.value as MemoryItem['category'])}
                  className="flex-1 px-3 py-2 rounded-xl text-xs bg-black/[0.04] dark:bg-white/[0.06] outline-none"
                >
                  <option value="Предпочтения">Предпочтения</option>
                  <option value="О пользователе">О пользователе</option>
                  <option value="Инструкции ИИ">Инструкции ИИ</option>
                  <option value="Характер Koto">Характер Koto</option>
                </select>
                <button
                  onClick={() => {
                    if (!memKey.trim() || !memVal.trim()) return;
                    setMemory([{ id: `m_${Date.now()}`, category: memCat, key: memKey.trim(), value: memVal.trim(), enabledForAi: true }, ...memory]);
                    setMemKey('');
                    setMemVal('');
                  }}
                  className="px-4 py-2 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-xs font-medium cursor-pointer"
                >
                  Добавить
                </button>
              </div>
              <div className="space-y-2">
                {memory.map((item) => (
                  <div key={item.id} className="flex items-start gap-3 p-3 rounded-xl bg-black/[0.03] dark:bg-white/[0.04] text-xs">
                    <input
                      type="checkbox"
                      checked={item.enabledForAi}
                      onChange={() => setMemory(memory.map((m) => (m.id === item.id ? { ...m, enabledForAi: !m.enabledForAi } : m)))}
                      className="mt-0.5 accent-[#66744e] w-3.5 h-3.5 shrink-0"
                    />
                    <div className="flex-1 min-w-0">
                      <p className="text-neutral-500 dark:text-neutral-400">{item.key} · {item.category}</p>
                      <p className="mt-0.5 text-sm">{item.value}</p>
                    </div>
                    <button onClick={() => setConfirmDeleteMemory(item)} className="opacity-50 hover:opacity-100 cursor-pointer">
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            </section>
              </div>
            )}
          </div>
        )}

        {/* TAB 5: LOCAL AI & WORKSPACE IDE */}
        {activeTab === 'local' && <LocalAiWorkspaceOverview />}

        {/* TAB 6: ANDROID PROJECT EXPLORER */}
        {activeTab === 'project' && <AndroidProjectExplorer />}
      </main>

      {/* Mobile Floating Bottom Dock */}
      <nav
        className="md:hidden fixed bottom-3 left-3 right-3 z-30 glass-dock rounded-2xl grid grid-cols-6 p-1"
        aria-label="Основная навигация"
      >
        {navItems.map((item) => {
          const active = activeTab === item.id;
          return (
            <button
              key={item.id}
              onClick={() => {
                setActiveTab(item.id);
                if (item.id !== 'providers') setProviderDetailOpen(false);
              }}
              className={`min-h-[48px] rounded-xl flex flex-col items-center justify-center gap-0.5 text-[10px] font-medium whitespace-nowrap shrink-0 cursor-pointer transition-colors ${
                active ? 'bg-black/[0.07] dark:bg-white/[0.11] text-[#66744e] dark:text-[#9baa82]' : 'text-neutral-600 dark:text-neutral-400'
              }`}
            >
              {item.icon}
              <span className="truncate max-w-full px-1">{item.label}</span>
            </button>
          );
        })}
      </nav>

      {/* Interactive Desktop Pet Overlay */}
      <DesktopPetOverlay
        visible={overlayVisible}
        mascotState={mascotState}
        autonomousWalk={autonomousWalk}
        isSpeaking={isSpeaking}
        isListening={isListening}
        messages={messages.map((m) => ({ id: m.id, role: m.role, text: m.text }))}
        chatInput={chatInput}
        chatBusy={chatBusy}
        agentSteps={agentSteps}
        agentProgress={agentProgress}
        onChatInputChange={setChatInput}
        onSend={sendMessage}
        onToggleListen={toggleListening}
        onSetMascotState={flashMascot}
        onApproveStep={approveStep}
        onDeclineStep={declineStep}
        onStopAgent={stopAgent}
        onUndoLast={hasUndoableRun ? () => undoAgentRun() : undefined}
        onStopOverlay={() => setOverlayVisible(false)}
      />

      {/* Delete Memory Confirmation Modal */}
      {confirmDeleteMemory && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 backdrop-blur-sm p-4">
          <div className="glass-dock rounded-3xl p-6 max-w-sm w-full space-y-4">
            <h3 className="text-base font-semibold">Удалить запись памяти?</h3>
            <p className="text-sm text-neutral-600 dark:text-neutral-400">
              «{confirmDeleteMemory.key}»: {confirmDeleteMemory.value}
            </p>
            <div className="flex justify-end gap-2">
              <button
                onClick={() => setConfirmDeleteMemory(null)}
                className="px-4 py-2 rounded-xl text-xs font-medium bg-black/[0.06] dark:bg-white/[0.1] cursor-pointer"
              >
                Отмена
              </button>
              <button
                onClick={() => {
                  setMemory((prev) => prev.filter((m) => m.id !== confirmDeleteMemory.id));
                  setConfirmDeleteMemory(null);
                }}
                className="px-4 py-2 rounded-xl text-xs font-medium bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 cursor-pointer"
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
