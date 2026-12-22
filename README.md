<div align="center">

# LumenScan

**A fast, compact, open-source document scanner for Android.**

No ads. No watermarks. No subscriptions. Your files stay yours.

[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#installation--updates)
[![Zero Ads](https://img.shields.io/badge/Ads-None-10B981?style=flat-square)](#privacy)
[![License](https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-2563EB?style=flat-square)](LICENSE)

[Why I Built LumenScan](#why-i-built-lumenscan) • [Features](#features) • [Quick Start](#how-to-use) • [Storage](#your-files--storage) • [Updates](#installation--updates) • [License](#license)

</div>

---

## Why I Built LumenScan

Popular scanner apps like **CamScanner**, **TapScanner**, **Adobe Scan**, **Microsoft Lens**, and **vFlat** often gate essential tools behind ads, watermarks, subscriptions, or locked app storage.

> **Creator's Note:** *"I built LumenScan because I was genuinely frustrated with everyday scanner apps forcing ads, watermarks, and recurring subscriptions just to scan or export a clean document. LumenScan is crafted strictly as a **free, non-profit, open-source** utility — no ad SDKs, no trackers, and no paywalls."*

**LumenScan** stays compact (~10 MB app size) while giving you sharp scans, offline OCR, flexible exports, cloud backup, and full control over where your files live.

| | LumenScan | Typical Commercial Scanners |
| :--- | :---: | :---: |
| Source availability | Public (Noncommercial) | Closed source |
| Ads & forced watermarks | **None** | Common on free tiers |
| Paid wall for HD PDF, OCR & tools | **None** | Often subscription-locked |
| Account required to scan | **No** | Frequently required |
| Visible local folder (`DCIM/Camera/LumenScan/`) | **Yes** | Often hidden in app storage |
| Choice of cloud (Google Drive + MEGA) | **Yes** | Single vendor lock-in |
| Auto-expiring temporary scans | **Yes** | Manual cleanup |

---

## Features

- **Sharp Scanning & Auto-Cleanup:** Multi-page camera scanning, selectable camera quality, curved-page straightening, shadow removal, **Printer / Magic Color / B&W / Grayscale** filters, and adjustable edge cropping with snap.
- **On-Device OCR & Text Search:** Extract and copy text from scans offline, and search across saved documents by title, tag, or recognized text.
- **Everyday Document Tools:** Front-and-back **ID Card Merge**, reusable **E-Signature**, privacy redaction, custom watermarks, and password-protected **PDF encryption**.
- **Flexible Exports:** Save or share as multi-page **PDF** (custom size, margins, orientation, and target KB size), **JPG**, **ZIP**, or **Word (`.docx`)**.
- **Smart Library & Vault:** Organize with **Important** (optional fingerprint/PIN lock), **All**, **Short-Term** (live countdown auto-expiry), custom folders, tags, and an **Expiry Bin** with optional 24-hour reminders.
- **One-Handed Design:** Thumb-zone search bars, filters, and navigation with Dark & Light modes, 4 theme styles, Home Screen Widget, Quick Settings Tile, and live background transfer progress (Pause / Resume / Cancel).
- **Zero-Waste Backups & Restore:** Preview estimated backup size (**Smart Compact** vs **Lossless**) before choosing where to save. Archives are created only after picking a destination — stream straight to a phone folder, or upload to `LumenScan/Backups/` on **Google Drive** or **MEGA** with one-tap restore from any source.
- **Built-In Diagnostics:** Local crash logs and storage cleanup tools (**Clean Unused** & **Clear Cache**) directly inside Settings.

---

## How to Use

1. **Scan or Import:** Tap **Scanner** to capture pages, use the Home Screen Widget, or share PDFs/photos directly into LumenScan from any app.
2. **Refine & Sign:** Drag corners to straighten, pick a clarity filter, merge ID sides, redact sensitive text, or add your signature.
3. **Organize:** Keep vital records in **Important** (with optional lock) and temporary slips in **Short-Term** so they expire automatically.
4. **Export or Back Up:** Share as PDF/DOCX/JPG, or open **Settings → Storage** to back up and restore via your phone, Google Drive, or MEGA.

---

## Your Files & Storage

When visible storage access is enabled in **Settings → Storage**, LumenScan keeps all files open and browsable in your File Manager — no hidden folders:

```text
Internal Storage/DCIM/Camera/LumenScan/
├── Raw/      # Original captures
├── Scans/    # Processed, signed & redacted pages
├── Index/    # Library metadata & saved signature
└── Cache/    # Temporary files (auto-cleaned)
```

Cloud backups on both **Google Drive** and **MEGA** are organized under **`LumenScan/Backups/`**.

---

## Installation & Updates

1. Download the latest APK from **GitHub Releases** and install it on Android 7.0 or newer.
2. Choose your update preference inside **Settings → App Updates**:
   - **Stable** — notifies only for new stable releases (`v1.0.x`, `v2.0.x`).
   - **Beta** — notifies for both beta (`v1.b1.x`) and stable releases.
   - **Off** — checks only when you tap **Check Now**.
3. Updates download in the background with live Android notification progress and always ask for your confirmation before installing.

- **Built-In Diagnostics & GitHub Inbox:** Local crash capture with one-tap **Report to GitHub**, plus official release signature verification & zero-ad integrity protection.

> **Developers:** Automated CI builds run via `.github/workflows/android-apk.yml`. Manual **Stable** and **Beta** releases can be published from **Actions → Publish LumenScan Release**. Official release APKs are cryptographically sealed against re-signing or ad-SDK injection; repackaged builds lock into read-only mode.

---

## Privacy

- **Zero ads, trackers, or analytics servers.**
- All scanning, editing, OCR, and exports happen locally on your device.
- Permissions are strictly minimal: **Camera** (scanning), **Biometric** (optional vault lock), **Notifications** (optional reminders & transfer status), **Internet** (optional cloud sync & update checks), and **All-Files Access** (optional, for visible `DCIM/Camera/LumenScan/` storage).

---

## Credits & License

Thanks to the open-source projects and platforms that make LumenScan possible: **Kotlin**, **Jetpack Compose & Material 3**, **AndroidX CameraX & ExifInterface**, **Android NDK / CMake**, **Google ML Kit**, **Google Drive API**, **MEGA**, and **JUnit 4**.

Licensed under the **[PolyForm Noncommercial License 1.0.0](LICENSE)** — free for personal, educational, and non-profit use. Commercial redistribution, paid clones, or ad-injected repackaging are strictly prohibited. Contributions and bug reports are welcome via GitHub Issues and Pull Requests.
