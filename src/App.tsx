export default function App() {
  const safeToDelete = [
    'src/',
    'index.html',
    'package.json',
    'bun.lock',
    'tsconfig.json',
    'vite.config.ts',
    'metadata.json',
    'SAFE_TO_DELETE_ON_GITHUB.md',
  ];

  const doNotTouch = [
    'app/                     (Kotlin, Compose UI, C++17 NDK, AndroidManifest, res)',
    'build.gradle.kts         (Root Gradle plugins config)',
    'settings.gradle.kts      (Gradle module & repository config)',
    'gradle.properties        (JVM memory & AndroidX build flags)',
    '.github/                 (GitHub Actions APK build, signing & rotation workflow)',
    '.gitignore               (Protects secrets, build outputs & local.properties)',
    'README.md                (Setup & OAuth instructions)',
    'LICENSE                  (Repository license)',
  ];

  return (
    <main className="min-h-screen bg-[#070A10] text-slate-100 flex items-center justify-center p-6">
      <div className="max-w-xl w-full rounded-2xl border border-slate-800 bg-slate-900/85 p-6 space-y-5">
        <div className="space-y-1.5">
          <p className="text-xs font-mono uppercase tracking-wider text-sky-400">
            Kotlin Android Project
          </p>
          <h1 className="text-2xl font-semibold tracking-tight">LumenScan</h1>
          <p className="text-sm text-slate-400">
            This repository is a native Android application written in Kotlin, Jetpack Compose,
            and C++17 NDK placed directly at the repository root (<code className="text-slate-200">app/</code>).
          </p>
        </div>

        <div className="rounded-xl border border-emerald-500/25 bg-emerald-950/20 p-4 text-xs text-slate-300 space-y-2">
          <p className="font-semibold text-emerald-300">
            Safe to Delete on GitHub (Dummy Web Preview Files)
          </p>
          <p className="text-slate-400">
            Only kept here so the web preview starts cleanly without errors. To keep your GitHub
            repository 100% pure Kotlin/Android, you can safely delete these:
          </p>
          <ul className="font-mono text-emerald-200/95 space-y-1 pt-0.5">
            {safeToDelete.map((item) => (
              <li key={item}>{item}</li>
            ))}
          </ul>
        </div>

        <div className="rounded-xl border border-rose-500/25 bg-rose-950/20 p-4 text-xs text-slate-300 space-y-2">
          <p className="font-semibold text-rose-300">
            Do NOT Touch or Delete on GitHub (Core Android &amp; CI Files)
          </p>
          <p className="text-slate-400">
            Deleting or renaming any of these will break Android Studio or GitHub Actions APK builds:
          </p>
          <ul className="font-mono text-rose-200/90 space-y-1 pt-0.5">
            {doNotTouch.map((item) => (
              <li key={item} className="whitespace-pre-wrap break-words">
                {item}
              </li>
            ))}
          </ul>
        </div>
      </div>
    </main>
  );
}
