<div align="center">

# LumenScan

**Fast, compact, privacy-first Android document scanner built with Kotlin, Jetpack Compose & a C++17 NDK imaging engine.**

![Android](https://img.shields.io/badge/Android-API%2024%2B%20(Target%2035)-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![NDK](https://img.shields.io/badge/Engine-C%2B%2B17%20NDK%20%2F%20CMake-00599C?style=flat-square&logo=cplusplus&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.3.1-02303A?style=flat-square&logo=gradle&logoColor=white)
![App Size](https://img.shields.io/badge/APK%20Size-~10.1%20MB-0EA5E9?style=flat-square)
![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=flat-square)

</div>

---

## Overview

LumenScan combines an ultra-light **~10 MB** Android app footprint with desktop-grade document scanning, flatbed dewarping, OCR, Word/PDF export, smart retention rules, and direct **Google Drive + MEGA Cloud** sync — all designed for **one-handed thumb-zone ergonomics** with a lightweight 3D embedded depth aesthetic.

---

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/settings-backup.jpg" alt="LumenScan Settings & Backup Dialog" width="280" />
      <br />
      <sub><b>Settings, Backup &amp; Thumb-Zone Navigation</b><br />Dark glass 3D depth UI with Local, Google Drive &amp; MEGA destinations</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/app-storage.jpg" alt="LumenScan Compact App Size" width="280" />
      <br />
      <sub><b>Compact ~10.1 MB App Footprint</b><br />Zero bundled bloat — native C++17 engine &amp; Play Services ML clients</sub>
    </td>
  </tr>
</table>
</div>

> **Privacy Note:** Only sanitized, personal-data-free original screenshots are committed here. Additional captures (Scanner, Filter Studio, Library, Cloud Browser) can be placed in `docs/screenshots/` anytime.

---

## Key Features

### Scanning & Native Imaging Engine
- **CameraX + Camera2 Hardware Control:** Selectable capture resolutions across supported back-camera sensor tiers.
- **C++17 NDK Pipeline (`-O3 -ffast-math`):** Fast native perspective correction, curved-page **flatbed deskew & dewarp**, enhancement filters (Printer, Magic Color, Grayscale, B&amp;W, Original), sharpening, brightness/contrast controls.
- **Interactive Crop Mesh:** Drag 4 corners or edge midpoints with optional **Magnetic Edge Snap** and fine straightening.
- **Play Services ML Integrations:** Thin client wrappers for **Document Scanner**, **Neural Subject Segmentation**, and **on-device OCR** (copy text, searchable index, deskew assist).
- **Document Tools:** ID Card dual-side merge, reusable transparent **E-Signature** stamp, privacy redaction, watermarking, and PDF encryption.
- **Export Formats:** Multi-page PDF (custom size, orientation, margins, quality), JPG images, ZIP archives, and **`.docx` Word** export.

### Smart Library & Lifecycle Management
- **Always-Visible Organization:** `⭐ Important` tab pinned alongside `All` (default startup focus), `Short-Term`, `Unassigned`, and custom folders/tags.
- **Optional Vault Lock:** Protect `⭐ Important` scans with Biometric / PIN / Pattern via Android `BiometricPrompt`.
- **Live Short-Term Auto-Expiry:** Exact-deadline live countdowns (`s left` / `m left`) automatically move expired temporary scans to the Expiry Bin without restarting the app.
- **Expiry Bin & Reminders:** Configurable retention window (`7–90 days` or `Manual`) plus optional 24-hour expiry notifications.
- **Quick Entry Points:** Home Screen Widget (`Quick Scan` / `Batch Scan`), Quick Settings Tile, long-press app shortcuts, and Android Share / Open-With intent filters for images & PDFs.

### Thumb-Zone UI & Live Transfer Center
- **3D Embedded Depth Design:** Crisp recessed wells, raised bevel controls, light & dark modes, and multiple gloss palettes (**Liquid Glass**, **Neon Cyber**, **Aurora**, **Amethyst**).
- **One-Handed Bottom Docks:** Category filter tabs, search bars, and cloud controls positioned within easy thumb reach.
- **Live Transfer Indicator & System Notifications:** Top-right progress ring with notification-panel dropdown supporting **Pause / Resume / Cancel**, mirrored live to Android's quiet system notification channel (`lumenscan_transfers`).

### Zero-Waste Backup & Unified Restore
- **Lazy ZIP Creation:** Compression mode (with live approximate `~MB` size estimates per mode) is chosen first; the `.zip` is created **only after** picking the final destination.
  - **Local Save:** Streams directly into your SAF-picked folder — zero duplicate cache copy.
  - **Cloud Upload:** Packs to temp cache, uploads to `LumenScan/Backups/`, and deletes the temp ZIP automatically on completion or cancellation.
- **Unified Restore Source Picker:** Restore directly from **Phone (Local ZIP)**, **Google Drive (`LumenScan/Backups`)**, or **MEGA Cloud (`LumenScan/Backups`)** with Zip-Slip path validation and atomic library merge.

### Dual Cloud Sync (Google Drive & MEGA)
- **Google Drive REST v3:** Direct account connect via Google Play Services (`AuthorizationClient`) with silent token refresh and organized `LumenScan/` & `LumenScan/Backups/` folders.
- **MEGA Cloud (End-to-End Encrypted):** Direct login with zero developer console setup; only an Android Keystore AES-256 encrypted session key is persisted (never your password).
- **Compact Cloud Browser:** Roll-up provider switcher (`GDrive` / `MEGA`), **`Lumen` | `Docs`** scope toggle showing only supported document extensions, and granular folder/file-type access controls.

### Visible User-Owned Storage (No Hidden Sandbox)
When All-Files access is granted (API 30+) or legacy write permission is enabled (API ≤ 28), LumenScan stores files transparently — with **no hidden `.` prefixes and no `.nomedia`**:

```text
Internal Storage/DCIM/Camera/LumenScan/
├── Raw/      # Original camera captures (src_*.jpg)
├── Scans/    # Processed, signed & redacted pages (out_*.jpg)
├── Index/    # library.json, backup index, draft & saved_signature.png
└── Cache/    # Temporary staging files (auto-cleaned & user-clearable)
```

- **Safe Lossless Migration:** Existing sandbox scans are verified byte-for-byte before removing old copies from app-internal storage.
- **Full User Control:** Direct **Open Folder**, **Clean Unused** (orphaned raw files), and **Clear Export Cache** controls in **Settings → Storage**, plus a built-in **Crash Logger & Diagnostics** panel.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin (JVM 17), C++17 (NDK / CMake) |
| **UI** | Jetpack Compose, Material 3, Custom 3D Depth Modifiers, Edge-to-Edge |
| **Camera** | CameraX 1.4.0 (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`) |
| **ML / OCR** | Play Services ML Kit (`text-recognition`, `document-scanner`, `subject-segmentation`) |
| **Cloud** | Google Drive REST v3 (`play-services-auth:21.2.0`), MEGA Encrypted API |
| **Storage** | JSON atomic index + visible `DCIM/Camera/LumenScan/` (SAF & fallback sandbox) |
| **Security** | Android BiometricPrompt, Keystore AES-256 session storage, Zip-Slip guard, PDF encryption |
| **Build** | Gradle 9.3.1, AGP / Compose Plugin, R8 minification & resource shrinking |

---

## Build & CI/CD

### Automated GitHub Actions Build
1. Push to `main` or `master` (or run manually via **Actions → Build LumenScan Android APK**).
2. The workflow configures JDK 17, Android SDK 35, preinstalled NDK & CMake, caches `.cxx`, and builds R8-shrunk release APKs.
3. Optional workflow input `build_all_abis` builds `arm64-v8a`, `armeabi-v7a`, and `universal` APKs (default builds fast `arm64-v8a`).
4. Version numbers are auto-derived from `GITHUB_RUN_NUMBER`:
   - `versionCode = runNumber`
   - `versionName = "${runNumber / 100}.${(runNumber / 10) % 10}.${runNumber % 10}"` (e.g., run `91` → `0.9.1`).
5. Download the signed APK from the workflow run's **Artifacts**.

### Local Build
```bash
# Run JVM unit tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Build shrunk release APK
./gradlew :app:assembleRelease
```

> **Optional Release Signing:** Set `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` as environment variables (or GitHub Secrets). Never commit private keystores or credentials.

---

## Cloud Setup Notes

### Google Drive (OAuth Client Setup for Release APKs)
To enable 1-tap Google Sign-In on your own signed build:
1. Open **Google Cloud Console → APIs & Services → Credentials → Create OAuth client ID → Android**.
2. Enter your app **Package Name** (`com.lumenscan.app`) and **APK SHA-1 Fingerprint**.
   - *Tip:* Developer/admin signing info is hidden from public users — unlock it inside **Settings → Quick Start & Reset → tap the version label 7 times**.
3. Enable **Google Drive API** in the same Google Cloud project.

### MEGA Cloud
No external setup or developer console registration is required — users sign in directly inside the Cloud tab.

---

## Project Structure

```text
app/src/main/
├── cpp/                     # C++17 native scanner engine (scanner_native.cpp, CMakeLists.txt)
├── java/com/lumenscan/app/
│   ├── camera/              # Camera2 hardware capabilities & resolution catalog
│   ├── drive/               # Google Drive OAuth/REST v3, MEGA API & cloud access rules
│   ├── model/               # Immutable document, page, backup & settings models
│   ├── nativebridge/        # JNI bridge & neural document segmenter
│   ├── state/               # Document edit state manager
│   ├── ui/
│   │   ├── components/      # Library, Scanner Hub, Filter Studio, Cloud, Settings, Transfers
│   │   ├── screens/         # Camera Scanner & Document Preview screens
│   │   └── theme/           # Material 3 theming & 3D depth modifiers
│   ├── utils/               # ScanStorage, PdfUtils, WordDocumentConverter, OCR, CrashLogger
│   └── widget/              # Home screen widget & Quick Settings tile
└── res/                     # Adaptive icon, shortcuts, widget layouts & FileProvider paths
```

---

## License

Licensed under the [Apache License 2.0](LICENSE).
