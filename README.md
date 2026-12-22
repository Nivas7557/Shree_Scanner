<div align="center">

# LumenScan

**A fast, compact, open-source Android document scanner built for clarity, privacy, and total file ownership.**

No ads. No forced watermarks. No subscriptions. No cloud lock-in.

[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--35)-3DDC84?style=flat-square&logo=android&logoColor=white)](#building-from-source)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#tech-stack)
[![Native C++](https://img.shields.io/badge/Engine-C%2B%2B17%20NDK-00599C?style=flat-square&logo=cplusplus&logoColor=white)](#features)
[![Zero Ads](https://img.shields.io/badge/Ads%20%26%20Trackers-None-10B981?style=flat-square)](#permissions--privacy)
[![License](https://img.shields.io/badge/License-Apache%202.0-2563EB?style=flat-square)](LICENSE)

[Why LumenScan](#why-lumenscan) • [Features](#features) • [Screenshots](#screenshots) • [Storage](#user-owned-storage) • [Tech Stack](#tech-stack) • [Build](#building-from-source) • [License](#license)

</div>

---

## Why LumenScan?

Modern mobile scanner apps such as **CamScanner**, **TapScanner**, **Adobe Scan**, **Microsoft Lens**, and **vFlat** have locked essential scanning features behind aggressive ads, recurring subscriptions, forced watermarks, mandatory accounts, or hidden proprietary app sandboxes.

**LumenScan** is a clean, open-source alternative engineered from the ground up to stay **lightweight (~10 MB app footprint)** while delivering high-precision native C++17 image processing, modern one-handed ergonomics, direct user-owned file storage, and optional end-to-end encrypted cloud sync.

| Capability | LumenScan | Typical Commercial Scanners *(CamScanner, TapScanner, Adobe Scan, Lens, vFlat)* |
| :--- | :---: | :---: |
| Open-source & auditable | Yes (Apache 2.0) | Proprietary |
| Ads & forced watermarks | **None** | Common on free tiers |
| Subscription / paywall for OCR, HD PDF, or tools | **None** | Frequently gated |
| Account required to scan locally | **No** | Often required |
| Native C++17 deskew & flatbed dewarp | **Yes** | Varies (often cloud-processed) |
| Visible, user-owned local storage (`DCIM/Camera/LumenScan/`) | **Yes** | Often hidden inside app sandbox |
| Dual direct cloud sync (Google Drive + MEGA E2EE) | **Yes** | Single vendor cloud lock-in |
| Zero-waste lazy ZIP backup & multi-source restore | **Yes** | Limited or paid |
| Biometric Vault lock for sensitive documents | **Yes** | Often premium-only |
| Live Short-Term auto-expiry & Expiry Bin | **Yes** | Manual cleanup |

---

## Screenshots

*Official app captures are organized inside `docs/screenshots/`. Add or update screenshots there to display them below.*

<!--
Uncomment after placing your images inside docs/screenshots/:

<div align="center">
<table>
  <tr>
    <td align="center" width="25%"><img src="docs/screenshots/library.jpg" width="200" alt="Library & Vault" /><br /><sub><b>Library &amp; Vault</b></sub></td>
    <td align="center" width="25%"><img src="docs/screenshots/scanner.jpg" width="200" alt="Scanner & Crop Mesh" /><br /><sub><b>Scanner &amp; Crop Mesh</b></sub></td>
    <td align="center" width="25%"><img src="docs/screenshots/cloud.jpg" width="200" alt="Cloud Sync Browser" /><br /><sub><b>Cloud Sync Browser</b></sub></td>
    <td align="center" width="25%"><img src="docs/screenshots/settings.jpg" width="200" alt="Settings & Backup" /><br /><sub><b>Settings &amp; Backup</b></sub></td>
  </tr>
</table>
</div>
-->

---

## Features

### Native C++17 Scanning & Imaging Engine
- **Hardware-Aware Capture:** CameraX + Camera2 integration with selectable sensor resolution tiers across supported back cameras.
- **High-Speed Native Pipeline:** Compiled with C++17 NDK (`-O3 -ffast-math`) for perspective warping, curved-page **flatbed deskew & dewarp**, sharpening, brightness/contrast tuning, and enhancement presets (**Printer**, **Magic Color**, **Grayscale**, **B&W**, **Original**).
- **Precision Crop Mesh:** Adjustable 4-corner and midpoint handles with optional **Magnetic Edge Snap** and fine-angle straightening.
- **Lightweight Play Services ML:** Uses thin client APIs for optional **AI Document Scanner**, **Neural Subject Segmentation**, and **on-device OCR** without bloating APK size with bundled models.

### Editing, Security & Export
- **Complete Document Toolkit:** Dual-side **ID Card Merge**, reusable transparent **E-Signature** stamp, privacy redaction, custom text watermarking, and password-protected **PDF encryption**.
- **Flexible Export Formats:** Multi-page **PDF** (configurable page size, orientation, margins, and quality), **JPG**, **ZIP**, and editable **Word (`.docx`)** documents.
- **Quick Entry Points:** Home Screen Widget (`Quick Scan` / `Batch Scan`), Quick Settings Tile, long-press app shortcuts, and system **Share / Open With** support for images and PDFs.

### Smart Library & Automated Retention
- **Structured Organization:** Pinned **Important** tab alongside **All** (default view), **Short-Term**, **Unassigned**, custom folders, tags, and OCR text search.
- **Biometric Vault Lock:** Protect **Important** scans with fingerprint, face, or device PIN/pattern using Android's native `BiometricPrompt`.
- **Live Short-Term Auto-Expiry:** Temporary scans (receipts, OTP slips, tickets) automatically count down in real time and move to the **Expiry Bin** at their deadline without reopening the app.
- **Expiry Bin & Reminders:** Configurable auto-purge intervals (`7–90 days` or `Manual`) with opt-in 24-hour reminder notifications.

### One-Handed Ergonomics & Transfer Center
- **Thumb-Zone Architecture:** Primary search bars, category tabs, and cloud controls sit comfortably within bottom thumb reach across phones, foldables, and tablets.
- **3D Embedded Depth Design:** Crisp recessed wells and raised bevel controls with zero heavy runtime overhead, Dark & Light modes, and selectable gloss palettes (**Liquid Glass**, **Neon Cyber**, **Aurora**, **Amethyst**).
- **Live Transfer Center:** Top-right progress indicator with a notification-style dropdown supporting **Pause / Resume / Cancel**, mirrored live to Android's quiet system notification channel.

### Dual Cloud Sync & Zero-Waste Backups
- **Google Drive & MEGA Cloud:** Browse organized `LumenScan/` folders, filter strictly by supported document extensions, switch providers via a compact roll-up switcher, and manage folder/file-type access controls.
- **End-to-End Encrypted Sessions:** MEGA integration stores only an Android Keystore **AES-256** encrypted session key — never your password.
- **Lazy Zero-Waste Backup Builder:** Preview live approximate `~MB` sizes for **Smart Compact (WebP)** vs **Lossless Full** modes before committing. The archive is built **only after** you pick a final destination:
  - **Local Save:** Streams directly to your chosen folder with no duplicate cache copy.
  - **Cloud Upload:** Uploads straight into `LumenScan/Backups/` and automatically removes temporary staging files on completion or cancellation.
- **Unified Restore Picker:** Restore directly from **Local Storage (ZIP)**, **Google Drive (`LumenScan/Backups`)**, or **MEGA Cloud (`LumenScan/Backups`)** with Zip-Slip path validation and atomic library merging.

### Built-In Diagnostics
- **Offline Crash Logger & Device Telemetry:** Captures stack traces and runtime memory/ABI snapshots locally for troubleshooting, with instant report copy/share and zero background analytics tracking.

---

## User-Owned Storage

LumenScan avoids hiding your documents inside inaccessible app sandboxes. When visible storage access is granted, files are organized openly with **no hidden `.` prefixes and no `.nomedia` files** — fully browsable, copyable, and manageable from any File Manager or Gallery:

```text
Internal Storage/DCIM/Camera/LumenScan/
├── Raw/        # Original camera captures (src_*.jpg)
├── Scans/      # Processed, signed & redacted pages (out_*.jpg)
├── Index/      # library.json, backup index, draft & saved_signature.png
└── Cache/      # Temporary staging files (auto-cleaned & user-clearable)
```

Cloud backups follow a matching hierarchy on both **Google Drive** and **MEGA Cloud**:

```text
LumenScan/
├── ...         # Synced documents & folders
└── Backups/    # Scheduled & manual backup archives (.zip)
```

- **Safe Sandbox Migration:** If you start in Android's default sandbox, enabling visible storage in **Settings → Storage** automatically verifies and moves existing scans byte-for-byte with zero data loss.
- **Direct Controls:** **Open Folder**, **Clean Unused** (orphaned raw files), and **Clear Export Cache** are available directly inside **Settings → Storage**.

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin (JVM 17), C++17 (Android NDK / CMake) |
| **UI Framework** | Jetpack Compose, Material 3, Edge-to-Edge, Custom 3D Depth Modifiers |
| **Camera** | CameraX 1.4.0 (`core`, `camera2`, `lifecycle`, `view`) |
| **Imaging & ML** | Native C++17 engine + Play Services ML Kit (`text-recognition`, `document-scanner`, `subject-segmentation`) |
| **Cloud & Auth** | Google Drive REST API v3 (`play-services-auth:21.2.0`), MEGA Encrypted API |
| **Media & Storage** | AndroidX ExifInterface 1.3.7, SAF, Atomic JSON Index, Visible `DCIM/Camera/LumenScan/` |
| **Security** | Android BiometricPrompt, Keystore AES-256 encryption, Zip-Slip validation, PDF encryption |
| **Build System** | Gradle 9.3.1, Android Gradle Plugin, R8 minification & resource shrinking |

---

## Building from Source

### Prerequisites
- **JDK 17**
- **Android SDK 35** (`minSdk 24`, `targetSdk 35`)
- **Android NDK** (`26.3.11579264` or newer) & **CMake** (`3.22.1+`)

### Local Commands
```bash
# Run JVM unit tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Build R8-shrunk release APK
./gradlew :app:assembleRelease
```

### Automated CI Builds (GitHub Actions)
This repository includes a GitHub Actions workflow (`.github/workflows/android-apk.yml`) that builds R8-shrunk, resource-trimmed release APKs automatically on push or manual dispatch:
- Reuses preinstalled runner SDK, NDK, and CMake with `.cxx` build caching.
- Supports optional `build_all_abis` input (`arm64-v8a`, `armeabi-v7a`, and `universal`).
- Derives `versionCode` and `versionName` cleanly from the workflow run number.
- Supports optional custom release signing via repository secrets (`RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`).

---

## Permissions & Privacy

LumenScan contains **no advertising SDKs, no third-party analytics, and no telemetry servers**. All scanning, OCR, PDF/DOCX export, and document management run locally on your device.

| Permission | Purpose |
| :--- | :--- |
| `CAMERA` | Capturing document pages via the in-app scanner. |
| `INTERNET` | Optional user-initiated cloud sync with Google Drive or MEGA. |
| `USE_BIOMETRIC` | Optional device lock protecting the **Important** vault. |
| `POST_NOTIFICATIONS` | Optional live transfer progress and 24-hour Short-Term expiry alerts. |
| `MANAGE_EXTERNAL_STORAGE` *(Optional)* | Used solely when you opt into visible `DCIM/Camera/LumenScan/` storage and public scan-folder auto-detection. |

---

## Acknowledgments & Credits

LumenScan stands on the shoulders of outstanding open-source projects and platform libraries:

- **[Kotlin](https://kotlinlang.org/)** & **[Jetpack Compose / Material 3](https://developer.android.com/compose)** — Modern declarative Android UI & coroutines.
- **[AndroidX CameraX](https://developer.android.com/media/camera/camerax)** & **[AndroidX ExifInterface](https://developer.android.com/jetpack/androidx/releases/exifinterface)** — Reliable multi-device camera capture and EXIF orientation handling.
- **[Android NDK & CMake](https://developer.android.com/ndk)** — High-performance native C++17 image processing.
- **[Google ML Kit (Play Services)](https://developers.google.com/ml-kit)** — Lightweight client interfaces for on-device OCR, document scanning, and subject segmentation.
- **[Google Drive REST API](https://developers.google.com/drive/api)** — Direct cloud file synchronization.
- **[MEGA](https://mega.io/)** — End-to-end encrypted cloud storage protocol support.
- **[JUnit 4](https://junit.org/junit4/)** — Fast local JVM unit testing.

---

## Contributing

Contributions, bug reports, translations, and feature suggestions are welcome. Please open an issue to discuss major changes before submitting a pull request, and keep commits focused, readable, and free of secrets or personal data.

---

## License

LumenScan is free and open-source software licensed under the **[Apache License 2.0](LICENSE)**.

Copyright © LumenScan Contributors. Third-party libraries remain the property of their respective authors and licenses.
