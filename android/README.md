# LumenScan Android (Kotlin + Jetpack Compose + C++17 NDK)

## Build APK Automatically on GitHub
1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab in your GitHub repository.
3. The **Build LumenScan Android APK** workflow compiles R8-shrunk `release` APKs (`arm64-v8a`, `armeabi-v7a`, and `universal`) using Android NDK + CMake + Gradle 8.10.2.
4. App version is derived automatically from `GITHUB_RUN_NUMBER`:
   - `versionCode = runNumber`
   - `versionName = "${runNumber / 100}.${(runNumber / 10) % 10}.${runNumber % 10}"` (e.g., run `5` -> `0.0.5`, run `12` -> `0.1.2`).
5. Download **LumenScan-release-apk-vX.Y.Z** from the workflow run's **Artifacts** section and install on your Android phone.

## Google Drive Sync (Automatic & Manual)
- **Automatic (System Accounts)**: Uses Google Play Services (`AuthorizationClient`) to select a Google account on your device. To authorize automatic sign-in on release APKs:
  1. Open Google Cloud Console → **APIs & Services → Credentials → Create Credentials → OAuth client ID → Android**.
  2. Set Package name to `com.lumenscan.app`.
  3. Paste the SHA-1 fingerprint shown in the GitHub Actions log (or copied directly from the app's Drive Connect screen).
  4. Enable **Google Drive API** in the same Google Cloud project.
- **Manual**: Enter a Google account email directly (or add one to your device), or paste a Google Drive OAuth 2.0 Access Token to connect immediately without Android SHA-1 setup.

## Optional: Remove Web Preview Placeholder on GitHub
If you want the GitHub repository to contain strictly Kotlin/Android files (`android/`, `.github/`, `LICENSE`, `.gitignore`), you may safely delete the root preview placeholder files:
- `src/`
- `index.html`
- `package.json`
- `tsconfig.json`
- `vite.config.ts`
- `metadata.json`
