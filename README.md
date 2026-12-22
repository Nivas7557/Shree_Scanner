<div align="center">

# ✨ LumenScan

### Fast, Compact, Zero-Ad Document Scanner for Android

**No ads. No watermarks. No subscriptions. Complete control over your files.**

[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#installation--updates)
[![Zero Ads](https://img.shields.io/badge/Ads_%26_Trackers-ZERO-10B981?style=for-the-badge&logo=adguard&logoColor=white)](#privacy)
[![Zero Watermarks](https://img.shields.io/badge/Watermarks-NONE-0EA5E9?style=for-the-badge)](#why-i-built-lumenscan)
[![100% Offline Engine](https://img.shields.io/badge/Core_Engine-100%25_Offline-8B5CF6?style=for-the-badge)](#what-makes-lumenscan-different)
[![License](https://img.shields.io/badge/PolyForm_Noncommercial-1.0.0-2563EB?style=for-the-badge)](LICENSE)

[Why I Built This](#-why-i-built-lumenscan) • [Standout Features](#-what-makes-lumenscan-different) • [All Tools](#-everyday-document-tools) • [Quick Start](#-how-to-use) • [Open Storage](#-your-files--storage) • [Updates](#-installation--updates)

</div>

---

## 💡 Why I Built LumenScan

If you have ever tried scanning an urgent ID card, exam form, or receipt on Android, you already know the frustration with **CamScanner**, **TapScanner**, **Adobe Scan**, **Microsoft Lens**, and **vFlat**:

> [!IMPORTANT]
> **Tired of paywalls on your own camera?**
> Most popular scanner apps force **full-screen ads**, stamp ugly **watermarks** on your documents, lock **OCR / HD PDFs / compression** behind monthly subscriptions, require mandatory sign-ins, or trap your scans inside hidden app folders.
>
> **LumenScan was built to end that.** It is a strictly **free, non-profit, open-source** utility crafted for everyday people — **zero ad SDKs, zero trackers, zero paywalls, and zero hidden tricks.**

| Feature | ✨ LumenScan | 💸 Commercial Scanners |
| :--- | :---: | :---: |
| **Price & Subscriptions** | 🟢 **100% Free Forever** | 🔴 Monthly / Yearly Paywalls |
| **Ads & Forced Watermarks** | 🟢 **Zero Ads · Zero Watermarks** | 🔴 Frequent Ads & Watermarked PDFs |
| **HD PDF, OCR & Word Export** | 🟢 **Unlocked & Offline** | 🔴 Subscription-Locked |
| **Account / Login to Scan** | 🟢 **Not Required** | 🔴 Often Mandatory |
| **Where Your Files Live** | 🟢 **Open `DCIM/Camera/LumenScan/`** | 🔴 Locked Inside Hidden App Sandbox |
| **Cloud Backup Freedom** | 🟢 **Phone + Google Drive + MEGA** | 🔴 Single Cloud / Paid Tier |
| **Auto-Expiring Temp Scans** | 🟢 **Built-In Live Countdown** | 🔴 Manual Cleanup Only |
| **App Footprint** | 🟢 **~10 MB Lightweight** | 🔴 80–180 MB Bloatware |

---

## 🚀 What Makes LumenScan Different

Features designed specifically to solve real-world headaches you rarely find together in free Android scanners:

- 📂 **Zero-Hiding Storage (`DCIM/Camera/LumenScan/`):** Unlike apps that lock scans inside private directories, LumenScan keeps `Raw/`, `Scans/`, `Index/`, and `Cache/` completely visible in your Phone File Manager. Your files stay yours.
- 📐 **Curved-Page Dewarp & Magnetic Edge Snap:** Multi-point mesh straightening flattens curved book pages and tilted rows, while magnetic handles lock effortlessly onto detected paper edges.
- ⏳ **Smart Auto-Expiring Short-Term Scans:** Scanning a one-time courier slip, ticket, or utility bill? Tag it **Short-Term** with a live countdown so it automatically moves to the **Expiry Bin** (with optional 24-hour alerts) instead of cluttering your library.
- ☁️ **Zero-Waste Dual-Cloud Backups (`Smart Compact` vs `Lossless Full`):** Preview the exact estimated backup size *before* creating any archive. Archives are built only after you pick your destination — **Phone Storage**, **Google Drive**, or **MEGA Encrypted Cloud** (`LumenScan/Backups/`) — with one-tap restore across any source.
- 🎯 **Portal-Ready Target-KB PDFs + Searchable OCR:** Compress exports to exact portal limits (`< 100 KB`, `< 200 KB`, `< 500 KB`, `< 1 MB`), embed an invisible searchable text layer inside PDFs, or convert pages to editable **Word (`.docx`)** — completely offline.
- 🎨 **One-Handed Studio UI (Gradient Glass or Solid Matte):** Thumb-zone bottom controls, **Dark & Light** modes, **4 fresh color palettes**, and an instant **Gradient / Solid** toggle, plus a Home Screen Widget, Quick Settings Tile, and Pause/Resume/Cancel background transfers.

---

## 🛠 Everyday Document Tools

- **Pro Filters & Capture:** Multi-page continuous camera, selectable MP capture resolution, shadow cleanup, and **Printer Pro / Magic Color / B&W Crisp / Grayscale / Ink Saver** filters.
- **ID Merge, Sign & Redact:** Front-and-back **ID Card Merge**, reusable **E-Signature** stamp, whiteout privacy redaction, custom watermarks, and **PDF password encryption**.
- **Vault & Organization:** Protect sensitive records in **Important** (optional fingerprint/PIN lock), organize into custom folders & tags, import directly from linked device folders, and run **Clean Unused / Clear Cache** anytime.

---

## ⚡ How to Use

1. **Scan or Import:** Tap **Scanner**, launch from the **Home Screen Widget / Quick Tile**, or share PDFs and photos directly into LumenScan from any app.
2. **Refine & Sign:** Adjust corner/curve handles with magnetic snap, apply a clarity filter, merge ID sides, redact private numbers, or stamp your signature.
3. **Organize Smartly:** Lock critical IDs inside **Important** and keep temporary receipts in **Short-Term** so they clean themselves up automatically.
4. **Export or Back Up:** Share as **PDF / DOCX / JPG / ZIP**, or open **Settings → Storage** to back up and restore via your Phone, Google Drive, or MEGA.

---

## 📁 Your Files & Storage

When visible storage access is enabled in **Settings → Storage**, everything is cleanly organized and browsable in your File Manager:

```text
Internal Storage/DCIM/Camera/LumenScan/
├── Raw/      # Original full-resolution captures
├── Scans/    # Processed, cropped, signed & redacted pages
├── Index/    # Library metadata & reusable E-Signature
└── Cache/    # Temporary export cache (auto-cleaned)
```

Cloud backups on both **Google Drive** and **MEGA** are neatly stored under **`LumenScan/Backups/`**.

---

## 🔄 Installation & Updates

1. Download the latest APK from **[GitHub Releases](../../releases)** and install on **Android 7.0+**.
2. Pick your preferred update mode in **Settings → App Updates**:
   - 🟢 **Stable** — notifies only for new stable releases (`v1.0.x`, `v2.0.x`).
   - 🟡 **Beta** — notifies for both beta (`v1.b1.x`) and stable releases.
   - ⚪ **Off** — checks only when you tap **Check Now**.
3. Updates download cleanly in the background with live Android notification progress and always ask your confirmation before installing.

> [!NOTE]
> **Built-In Diagnostics & Tamper Shield:** Local crash & HTTP error capture with one-tap **Report to GitHub**, paired with cryptographic release signature verification and zero-ad protection. Repackaged or ad-injected clones automatically lock into read-only mode.

> [!TIP]
> **For Maintainers:** Automated CI builds run via `.github/workflows/android-apk.yml`. Manual **Stable** and **Beta** releases can be published from **Actions → Publish LumenScan Release** with independent monotonic versioning and duplicate release protection.

---

## 🔒 Privacy

- 🚫 **Zero ads, trackers, telemetry, or analytics servers.**
- 📱 **100% on-device processing:** Scanning, dewarping, OCR, PDF encryption, and `.docx` conversion run locally.
- 🔑 **Strict least-privilege permissions:** Only **Camera** (scanning), **Biometric** (optional vault lock), **Notifications** (optional reminders & transfer progress), **Internet** (optional cloud sync & update checks), and **All-Files Access** (optional, for visible `DCIM/Camera/LumenScan/` storage).

---

## 🙏 Credits & License

Built with gratitude using **Kotlin**, **Jetpack Compose & Material 3**, **AndroidX CameraX & ExifInterface**, **Android NDK / CMake**, **Google ML Kit**, **Google Drive API**, **MEGA**, and **JUnit 4**.

Licensed under the **[PolyForm Noncommercial License 1.0.0](LICENSE)** — 100% free for personal, educational, and non-profit use. Commercial redistribution, paid clones, or ad-injected repackaging are strictly prohibited. Issues, ideas, and Pull Requests are always welcome!
