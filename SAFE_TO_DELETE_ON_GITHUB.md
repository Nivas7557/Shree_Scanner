# GitHub Cleanup Guide — LumenScan (Kotlin Android Project)

This repository is a **native Android application** (Kotlin + Jetpack Compose + C++17 NDK) placed directly at the repository root (`app/`).

A few small web-preview placeholder files are included only so the browser preview starts cleanly without errors.

---

## ✅ SAFE TO DELETE on GitHub (Optional Cleanup)
If you want your GitHub repository to be **100% pure Android / Kotlin**, you can safely delete all of the following files/folders (including this guide file):

- `src/` — Dummy web preview UI (`App.tsx`, `main.tsx`, `index.css`)
- `index.html` — Web preview HTML entry
- `package.json` — Web preview npm config
- `tsconfig.json` — TypeScript config for web preview
- `vite.config.ts` — Vite bundler config for web preview
- `metadata.json` — Workspace preview metadata
- `SAFE_TO_DELETE_ON_GITHUB.md` — This guide file itself

> **Tip:** We added `.gitattributes` so GitHub Linguist automatically ignores the web scaffolding and already shows your repository as **100% Kotlin & C++** without needing to delete anything!

> **Note:** Deleting these files will **NOT** affect Android Studio or GitHub Actions APK builds in any way. (Only keep them if you continue opening the workspace in web preview mode.)

---

## 🚫 DO NOT TOUCH OR DELETE on GitHub (Required for App & APK Builds)
Never delete, move, or rename any of the following files or folders — they are required for **Android Studio**, **Gradle**, **C++ NDK**, and **GitHub Actions APK builds**:

- `app/` — Complete Android app source (`src/main/java/...`, `src/main/cpp/scanner_native.cpp`, `CMakeLists.txt`, `AndroidManifest.xml`, `res/`, `build.gradle.kts`, `proguard-rules.pro`)
- `build.gradle.kts` — Root Gradle Android & Kotlin plugin definitions
- `settings.gradle.kts` — Gradle project name (`LumenScan`) and `:app` module wiring
- `gradle.properties` — Gradle JVM memory, parallel build, and AndroidX flags
- `.github/workflows/android-apk.yml` — Automated Release APK build, `aapt2` verification, persistent signing keystore, and private repo rotation workflow
- `.gitignore` — Prevents accidentally committing build folders, `local.properties`, or secrets
- `README.md` — Project & Google Drive OAuth setup documentation
- `LICENSE` — Repository license

---

## 🔒 Never Commit Manually (Already Ignored in `.gitignore`)
Never upload these to a public or source repo manually:
- `local.properties`
- `*.jks` / `*.keystore` signing keys (handled securely via GitHub Secrets / private storage repo)
- `google-services.json` or `.env` files
- `app/build/`, `app/.cxx/`, `.gradle/`, `node_modules/`
