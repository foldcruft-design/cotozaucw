import React, { useState } from 'react';
import {
  Cpu,
  ShieldCheck,
  FolderCode,
  GitCompare,
  Search,
  Database,
  Archive,
  CloudOff,
  HardDrive,
} from 'lucide-react';

type RouterModeId = 'OFFLINE' | 'BALANCED' | 'PERFORMANCE' | 'MANUAL';
type ProfileId = 'ECO' | 'BALANCED' | 'PERFORMANCE';

const ROUTER_MODES: Array<{ id: RouterModeId; label: string; desc: string }> = [
  {
    id: 'OFFLINE',
    label: 'Offline',
    desc: 'Строго локальный инференс. Все запросы к облачным ИИ и веб-поиск полностью заблокированы.',
  },
  {
    id: 'BALANCED',
    label: 'Balanced',
    desc: 'Автовыбор оптимальной локальной модели; облако используется только по явному разрешению.',
  },
  {
    id: 'PERFORMANCE',
    label: 'Performance',
    desc: 'Крупнейшая совместимая локальная модель с упором на скорость и глубокий контекст.',
  },
  {
    id: 'MANUAL',
    label: 'Manual',
    desc: 'Всегда запускать конкретную GGUF-модель, выбранную пользователем.',
  },
];

const PERF_PROFILES: Array<{ id: ProfileId; label: string; threads: string; ctx: string; kv: string }> = [
  { id: 'ECO', label: 'Экономичный', threads: '3 потока', ctx: 'до 2K', kv: 'Q8_0' },
  { id: 'BALANCED', label: 'Сбалансированный', threads: '5 потоков', ctx: 'до 4K', kv: 'Q8_0' },
  { id: 'PERFORMANCE', label: 'Максимальный', threads: '6 потоков', ctx: 'до 8K', kv: 'FP16' },
];

const CATALOG_SAMPLE = [
  { name: 'Qwen3 0.6B', quant: 'Q4_K_M', size: '0.4 ГБ', ram: '1.1 ГБ', purpose: 'Быстрые команды', ru: 'Хороший', license: 'Apache-2.0' },
  { name: 'Qwen3 1.7B', quant: 'Q4_K_M', size: '1.1 ГБ', ram: '1.9 ГБ', purpose: 'Универсальная', ru: 'Отличный', license: 'Apache-2.0' },
  { name: 'Qwen3 4B', quant: 'Q4_K_M', size: '2.5 ГБ', ram: '3.4 ГБ', purpose: 'Универсальная', ru: 'Отличный', license: 'Apache-2.0' },
  { name: 'Qwen3 8B', quant: 'Q4_K_M', size: '5.0 ГБ', ram: '6.2 ГБ', purpose: 'Глубокий диалог', ru: 'Отличный', license: 'Apache-2.0' },
  { name: 'Qwen2.5-Coder 7B', quant: 'Q4_K_M', size: '4.7 ГБ', ram: '5.8 ГБ', purpose: 'Код и проекты', ru: 'Отличный', license: 'Apache-2.0' },
  { name: 'SmolLM3 3B', quant: 'Q4_K_M', size: '1.9 ГБ', ram: '2.7 ГБ', purpose: 'Компактная', ru: 'Хороший', license: 'Apache-2.0' },
  { name: 'DeepSeek-R1-Distill 7B', quant: 'Q4_K_M', size: '4.7 ГБ', ram: '5.9 ГБ', purpose: 'Рассуждения', ru: 'Отличный', license: 'MIT' },
];

export function LocalAiWorkspaceOverview() {
  const [routerMode, setRouterMode] = useState<RouterModeId>('OFFLINE');
  const [profile, setProfile] = useState<ProfileId>('BALANCED');
  const [section, setSection] = useState<'models' | 'workspace'>('models');

  const activeRouter = ROUTER_MODES.find((m) => m.id === routerMode)!;
  const activeProfile = PERF_PROFILES.find((p) => p.id === profile)!;

  return (
    <section className="space-y-5">
      <div className="koto-glass rounded-3xl p-5 sm:p-6">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-semibold tracking-tight text-neutral-900 dark:text-white">
              Локальный ИИ и Workspace IDE
            </h1>
            <p className="text-sm text-neutral-600 dark:text-neutral-400 mt-1">
              Нативный llama.cpp (NDK, CMake, JNI, ARM64) и среда разработки проектов внутри SAF-папки.
            </p>
          </div>
          <div className="inline-flex rounded-xl p-1 bg-black/5 dark:bg-white/10 self-start">
            <button
              onClick={() => setSection('models')}
              className={`px-4 py-2 rounded-lg text-sm font-medium transition cursor-pointer whitespace-nowrap ${
                section === 'models'
                  ? 'bg-white dark:bg-[#242a32] text-neutral-900 dark:text-white shadow-sm'
                  : 'text-neutral-600 dark:text-neutral-400'
              }`}
            >
              Локальные модели
            </button>
            <button
              onClick={() => setSection('workspace')}
              className={`px-4 py-2 rounded-lg text-sm font-medium transition cursor-pointer whitespace-nowrap ${
                section === 'workspace'
                  ? 'bg-white dark:bg-[#242a32] text-neutral-900 dark:text-white shadow-sm'
                  : 'text-neutral-600 dark:text-neutral-400'
              }`}
            >
              Workspace IDE
            </button>
          </div>
        </div>

        <div className="mt-4 rounded-2xl border border-black/8 dark:border-white/10 bg-black/[0.03] dark:bg-white/[0.04] px-4 py-3 text-xs text-neutral-600 dark:text-neutral-300 leading-relaxed">
          Веб-интерфейс показывает конфигурацию и каталог. Настоящий офлайн-инференс GGUF через{' '}
          <span className="font-mono">libkoto_llama.so</span>, импорт файлов и SAF-доступ работают
          непосредственно в собранном Android APK (ARM64).
        </div>
      </div>

      {section === 'models' ? (
        <div className="space-y-5">
          <div className="grid md:grid-cols-2 gap-4">
            <div className="koto-glass rounded-3xl p-5 space-y-3">
              <div className="flex items-center justify-between">
                <span className="font-semibold text-neutral-900 dark:text-white flex items-center gap-2">
                  <ShieldCheck className="w-4 h-4 text-[#66744e]" /> Smart Model Router
                </span>
                {routerMode === 'OFFLINE' && (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-[#66744e]">
                    <CloudOff className="w-3.5 h-3.5" /> Облако заблокировано
                  </span>
                )}
              </div>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-1.5 rounded-xl p-1 bg-black/5 dark:bg-white/10">
                {ROUTER_MODES.map((m) => (
                  <button
                    key={m.id}
                    onClick={() => setRouterMode(m.id)}
                    className={`py-2 px-2 rounded-lg text-xs font-medium transition cursor-pointer ${
                      routerMode === m.id
                        ? 'bg-white dark:bg-[#242a32] text-neutral-900 dark:text-white shadow-sm'
                        : 'text-neutral-600 dark:text-neutral-400'
                    }`}
                  >
                    {m.label}
                  </button>
                ))}
              </div>
              <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">{activeRouter.desc}</p>
            </div>

            <div className="koto-glass rounded-3xl p-5 space-y-3">
              <div className="flex items-center justify-between">
                <span className="font-semibold text-neutral-900 dark:text-white flex items-center gap-2">
                  <Cpu className="w-4 h-4 text-[#66744e]" /> OnePlus Ace 3 (SM8550)
                </span>
                <span className="text-xs font-medium text-[#66744e]">16 ГБ LPDDR5X · UFS 4.0</span>
              </div>
              <div className="grid grid-cols-3 gap-1.5 rounded-xl p-1 bg-black/5 dark:bg-white/10">
                {PERF_PROFILES.map((p) => (
                  <button
                    key={p.id}
                    onClick={() => setProfile(p.id)}
                    className={`py-2 px-2 rounded-lg text-xs font-medium transition cursor-pointer truncate ${
                      profile === p.id
                        ? 'bg-white dark:bg-[#242a32] text-neutral-900 dark:text-white shadow-sm'
                        : 'text-neutral-600 dark:text-neutral-400'
                    }`}
                  >
                    {p.label}
                  </button>
                ))}
              </div>
              <div className="flex flex-wrap gap-4 text-xs text-neutral-600 dark:text-neutral-300">
                <span>Потоки: <strong>{activeProfile.threads}</strong></span>
                <span>Контекст: <strong>{activeProfile.ctx}</strong></span>
                <span>KV-кэш: <strong>{activeProfile.kv}</strong></span>
                <span>Резерв RAM: <strong>≥ 4 ГБ</strong></span>
              </div>
              <p className="text-[11px] text-neutral-500 dark:text-neutral-400">
                По умолчанию активен CPU ARM64 (NEON/FP16/DotProd). Экспериментальный Vulkan включается
                только отдельной опцией сборки CI; неподтверждённый NPU не заявляется.
              </p>
            </div>
          </div>

          <div className="koto-glass rounded-3xl p-5 space-y-3">
            <div className="flex items-center justify-between flex-wrap gap-2">
              <h2 className="text-base font-semibold text-neutral-900 dark:text-white flex items-center gap-2">
                <HardDrive className="w-4 h-4 text-[#66744e]" /> Каталог open-weight GGUF моделей
              </h2>
              <span className="text-xs text-neutral-500 dark:text-neutral-400">
                HTTPS allowlist · проверка GGUF и SHA-256 · докачка Range
              </span>
            </div>
            <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
              {CATALOG_SAMPLE.map((m) => (
                <div
                  key={m.name}
                  className="rounded-2xl border border-black/8 dark:border-white/10 bg-white/55 dark:bg-white/[0.04] p-4 space-y-1.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-semibold text-sm text-neutral-900 dark:text-white truncate">{m.name}</span>
                    <span className="text-[11px] font-mono text-neutral-500 dark:text-neutral-400 shrink-0">{m.quant}</span>
                  </div>
                  <div className="text-xs text-neutral-600 dark:text-neutral-400">
                    {m.purpose} · Русский: {m.ru}
                  </div>
                  <div className="text-[11px] text-neutral-500 dark:text-neutral-400 flex items-center justify-between pt-1">
                    <span>{m.size} / ~{m.ram} RAM</span>
                    <span>{m.license}</span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      ) : (
        <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
          {[
            {
              icon: <FolderCode className="w-4 h-4 text-[#66744e]" />,
              title: 'Файловое дерево SAF',
              desc: 'Чтение, создание, редактирование и удаление строго внутри выбранной папки проекта. Без shell, без root и без выхода за пределы SAF.',
            },
            {
              icon: <GitCompare className="w-4 h-4 text-[#66744e]" />,
              title: 'Unified Diff и версии',
              desc: 'Построчное сравнение до сохранения, автоматический снимок перед каждой правкой и восстановление любой предыдущей версии файла.',
            },
            {
              icon: <Search className="w-4 h-4 text-[#66744e]" />,
              title: 'Глобальный поиск',
              desc: 'Быстрый текстовый поиск по всем исходникам проекта с мгновенным переходом к нужной строке в редакторе.',
            },
            {
              icon: <Database className="w-4 h-4 text-[#66744e]" />,
              title: 'Локальный RAG-индекс',
              desc: 'Извлечение символов, импортов, карты зависимостей и релевантных фрагментов кода для контекста локальных моделей.',
            },
            {
              icon: <Archive className="w-4 h-4 text-[#66744e]" />,
              title: 'Шаблоны и экспорт ZIP',
              desc: 'Создание проектов Android Compose + CI, HTML/CSS/JS и Python-утилит с экспортом архива через системную кнопку «Поделиться».',
            },
            {
              icon: <Cpu className="w-4 h-4 text-[#66744e]" />,
              title: 'Честно про компиляцию',
              desc: 'Сборка Gradle/APK на телефоне недоступна без JDK и Android SDK. Приложение готовит проект и экспортирует его для GitHub Actions.',
            },
          ].map((card) => (
            <div key={card.title} className="koto-glass rounded-3xl p-5 space-y-2">
              <div className="flex items-center gap-2 font-semibold text-sm text-neutral-900 dark:text-white">
                {card.icon}
                {card.title}
              </div>
              <p className="text-xs text-neutral-600 dark:text-neutral-400 leading-relaxed">{card.desc}</p>
            </div>
          ))}
        </div>
      )}
    </section>
  );
}
