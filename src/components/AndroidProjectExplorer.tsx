import React, { useEffect, useMemo, useState } from 'react';
import { Download, FileCode2, Folder, Image as ImageIcon, Check, Copy } from 'lucide-react';
import { TURNAROUND_GALLERY } from '../data/kotoConfig';

interface ManifestFile {
  path: string;
  size: number;
  isBinary: boolean;
  content?: string;
}

interface ProjectManifest {
  projectName: string;
  packageName: string;
  zipUrl: string;
  zipSizeBytes: number;
  uncompressedBytes: number;
  fileCount: number;
  files: ManifestFile[];
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`;
}

export const AndroidProjectExplorer: React.FC = () => {
  const [manifest, setManifest] = useState<ProjectManifest | null>(null);
  const [selectedPath, setSelectedPath] = useState<string>('.github/workflows/build.yml');
  const [filter, setFilter] = useState('');
  const [subView, setSubView] = useState<'files' | 'assets'>('files');
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetch('/downloads/project-manifest.json')
      .then((res) => {
        if (!res.ok) throw new Error('Не удалось загрузить манифест проекта');
        return res.json();
      })
      .then((data: ProjectManifest) => {
        setManifest(data);
      })
      .catch((err) => setError(err instanceof Error ? err.message : 'Ошибка загрузки'));
  }, []);

  const filteredFiles = useMemo(() => {
    if (!manifest) return [];
    const q = filter.trim().toLowerCase();
    return manifest.files.filter((f) => !q || f.path.toLowerCase().includes(q));
  }, [manifest, filter]);

  const activeFile = manifest?.files.find((f) => f.path === selectedPath) ?? filteredFiles[0];

  const handleCopy = () => {
    if (!activeFile?.content) return;
    navigator.clipboard.writeText(activeFile.content);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1600);
  };

  if (error) {
    return (
      <div className="glass-panel rounded-3xl p-8 text-sm text-red-600 dark:text-red-400">
        {error}
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="glass-panel rounded-3xl p-6 flex flex-col lg:flex-row lg:items-center lg:justify-between gap-6">
        <div className="space-y-1.5">
          <h2 className="text-2xl font-semibold tracking-tight text-neutral-900 dark:text-neutral-100">
            Android Studio и GitHub Actions
          </h2>
          <p className="text-sm text-neutral-600 dark:text-neutral-400">
            {manifest
              ? `${manifest.fileCount} файлов · ${formatBytes(manifest.zipSizeBytes)} ZIP · Gradle 8.10.2 · Kotlin 2.0.21 · AGP 8.7.3`
              : 'Загрузка структуры проекта…'}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3 shrink-0">
          <div className="flex items-center gap-1 p-1 rounded-xl bg-black/5 dark:bg-white/5">
            <button
              onClick={() => setSubView('files')}
              className={`px-3.5 py-2 text-xs font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                subView === 'files'
                  ? 'bg-white dark:bg-neutral-800 text-neutral-900 dark:text-white shadow-sm'
                  : 'text-neutral-600 dark:text-neutral-400'
              }`}
            >
              Исходники
            </button>
            <button
              onClick={() => setSubView('assets')}
              className={`px-3.5 py-2 text-xs font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                subView === 'assets'
                  ? 'bg-white dark:bg-neutral-800 text-neutral-900 dark:text-white shadow-sm'
                  : 'text-neutral-600 dark:text-neutral-400'
              }`}
            >
              Спрайты Koto
            </button>
          </div>
          <a
            href="/downloads/koto-android-companion.zip"
            download="koto-android-companion.zip"
            className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900 text-sm font-medium hover:opacity-90 transition-opacity whitespace-nowrap shrink-0"
          >
            <Download className="w-4 h-4" />
            Скачать ZIP для GitHub
          </a>
        </div>
      </div>

      {subView === 'assets' ? (
        <div className="space-y-6">
          <div className="grid grid-cols-2 md:grid-cols-3 gap-4">
            {TURNAROUND_GALLERY.map((item) => (
              <div key={item.file} className="glass-panel rounded-2xl p-5 flex flex-col items-center gap-3">
                <div className="w-full aspect-square flex items-center justify-center rounded-xl bg-black/[0.03] dark:bg-white/[0.04] p-3">
                  <img
                    src={item.src}
                    alt={item.label}
                    referrerPolicy="no-referrer"
                    className="w-full h-full object-contain"
                  />
                </div>
                <div className="w-full text-left">
                  <p className="text-sm font-medium text-neutral-900 dark:text-neutral-100">{item.label}</p>
                  <p className="text-xs font-mono text-neutral-500 dark:text-neutral-400 truncate">{item.file}</p>
                </div>
              </div>
            ))}
          </div>

          <div className="glass-panel rounded-2xl p-6 flex flex-col sm:flex-row items-center gap-6">
            <img
              src="/koto/koto_icon.png"
              alt="Иконка приложения Koto"
              referrerPolicy="no-referrer"
              className="w-20 h-20 rounded-full shrink-0"
            />
            <div className="space-y-1 text-center sm:text-left">
              <h3 className="text-base font-semibold text-neutral-900 dark:text-neutral-100">
                Иконки Android (mdpi–xxxhdpi + Adaptive Icon)
              </h3>
              <p className="text-sm text-neutral-600 dark:text-neutral-400">
                Сгенерированы из оригинального фронтального ракурса Koto без искажений и встроены в архив вместе с `koto_reference_sheet.png`.
              </p>
            </div>
          </div>
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-stretch">
          <div className="lg:col-span-4 glass-panel rounded-3xl p-4 flex flex-col max-h-[580px]">
            <input
              type="text"
              value={filter}
              onChange={(e) => setFilter(e.target.value)}
              placeholder="Фильтр файлов…"
              className="w-full px-3.5 py-2.5 mb-3 rounded-xl text-sm bg-black/[0.04] dark:bg-white/[0.06] text-neutral-900 dark:text-neutral-100 placeholder:text-neutral-500 outline-none focus:ring-2 focus:ring-[#7b8862]/60"
            />
            <div className="overflow-y-auto space-y-0.5 pr-1 flex-1">
              {filteredFiles.map((file) => {
                const isSelected = activeFile?.path === file.path;
                return (
                  <button
                    key={file.path}
                    onClick={() => setSelectedPath(file.path)}
                    className={`w-full text-left px-3 py-2 rounded-xl flex items-center justify-between gap-2 text-xs transition-colors cursor-pointer ${
                      isSelected
                        ? 'bg-neutral-900 text-white dark:bg-neutral-100 dark:text-neutral-900'
                        : 'text-neutral-700 dark:text-neutral-300 hover:bg-black/[0.04] dark:hover:bg-white/[0.05]'
                    }`}
                  >
                    <span className="flex items-center gap-2 min-w-0">
                      {file.isBinary ? (
                        <ImageIcon className="w-3.5 h-3.5 shrink-0 opacity-70" />
                      ) : file.path.includes('/') ? (
                        <FileCode2 className="w-3.5 h-3.5 shrink-0 opacity-70" />
                      ) : (
                        <Folder className="w-3.5 h-3.5 shrink-0 opacity-70" />
                      )}
                      <span className="font-mono truncate">{file.path}</span>
                    </span>
                    <span className="tabular-nums opacity-65 shrink-0">{formatBytes(file.size)}</span>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="lg:col-span-8 glass-panel rounded-3xl p-5 flex flex-col max-h-[580px]">
            <div className="flex items-center justify-between gap-4 pb-3 border-b border-black/8 dark:border-white/10">
              <span className="text-xs font-mono text-neutral-700 dark:text-neutral-300 truncate">
                {activeFile?.path ?? 'Выберите файл'}
              </span>
              {activeFile?.content && (
                <button
                  onClick={handleCopy}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium bg-black/[0.05] dark:bg-white/[0.08] text-neutral-800 dark:text-neutral-200 hover:opacity-80 transition-opacity shrink-0 cursor-pointer"
                >
                  {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                  {copied ? 'Скопировано' : 'Копировать'}
                </button>
              )}
            </div>
            <div className="flex-1 overflow-auto mt-3">
              {activeFile?.content ? (
                <pre className="text-xs font-mono leading-relaxed text-neutral-800 dark:text-neutral-200 whitespace-pre">
                  {activeFile.content}
                </pre>
              ) : (
                <div className="h-full flex flex-col items-center justify-center py-12 text-center gap-2 text-neutral-500 dark:text-neutral-400">
                  <ImageIcon className="w-8 h-8 opacity-50" />
                  <p className="text-sm">Бинарный ресурс включён в ZIP-архив ({activeFile ? formatBytes(activeFile.size) : ''})</p>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      <div className="glass-panel rounded-3xl p-6 grid grid-cols-1 md:grid-cols-3 gap-6 text-sm">
        <div>
          <h3 className="font-semibold text-neutral-900 dark:text-neutral-100 mb-1.5">01. Загрузите в GitHub</h3>
          <p className="text-neutral-600 dark:text-neutral-400 leading-relaxed">
            Распакуйте архив и загрузите все файлы в корень репозитория, обязательно включая скрытую папку `.github/workflows/`.
          </p>
        </div>
        <div>
          <h3 className="font-semibold text-neutral-900 dark:text-neutral-100 mb-1.5">02. Запустите сборку</h3>
          <p className="text-neutral-600 dark:text-neutral-400 leading-relaxed">
            Откройте вкладку Actions → Build Debug APK. Workflow автоматически прогонит unit-тесты, Android Lint и соберёт APK.
          </p>
        </div>
        <div>
          <h3 className="font-semibold text-neutral-900 dark:text-neutral-100 mb-1.5">03. Статус компиляции</h3>
          <p className="text-neutral-600 dark:text-neutral-400 leading-relaxed">
            В этой облачной среде отсутствуют JDK 17 и Android SDK, поэтому локальный запуск `./gradlew assembleDebug` не выполнялся — сборка происходит в GitHub Actions.
          </p>
        </div>
      </div>
    </div>
  );
};
