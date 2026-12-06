export default function App() {
  return (
    <main className="min-h-screen bg-[#070A10] text-slate-100 flex items-center justify-center p-6">
      <div className="max-w-lg w-full rounded-2xl border border-slate-800 bg-slate-900/80 p-6 space-y-4">
        <div className="space-y-1">
          <p className="text-xs font-mono uppercase tracking-wider text-sky-400">
            Kotlin Android Project
          </p>
          <h1 className="text-2xl font-semibold tracking-tight">LumenScan</h1>
          <p className="text-sm text-slate-400">
            This repository is a native Android application written in Kotlin, Jetpack Compose,
            and C++17 NDK under <code className="text-slate-200">/android</code>.
          </p>
        </div>

        <div className="rounded-xl border border-slate-800 bg-slate-950/70 p-4 text-xs text-slate-300 space-y-2">
          <p className="font-semibold text-slate-200">
            Dummy Preview Files (safe to delete on GitHub)
          </p>
          <p className="text-slate-400">
            Only kept here so the web preview starts cleanly without errors. To keep your GitHub
            repository 100% Kotlin/Android, you can delete:
          </p>
          <ul className="font-mono text-sky-300 space-y-1">
            <li>src/</li>
            <li>index.html</li>
            <li>package.json</li>
            <li>tsconfig.json</li>
            <li>vite.config.ts</li>
            <li>metadata.json</li>
          </ul>
        </div>
      </div>
    </main>
  );
}
