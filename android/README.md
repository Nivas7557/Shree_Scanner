# LumenScan Android (Kotlin + Jetpack Compose + C++17 NDK)

## Build APK Automatically on GitHub
1. Push this entire repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab in your GitHub repository.
3. The **Build LumenScan Android APK** workflow compiles both `debug` and R8-shrunk `release` APKs (`arm64-v8a`, `armeabi-v7a`, and `universal`) using Android NDK + CMake + Gradle 8.10.2.
4. Download **LumenScan-release-apk** from the workflow run's **Artifacts** section and install on your Android phone.

## Enable Google Drive Sync on Your Device
Google Play Services OAuth (`AuthorizationClient`) verifies your Android app's package name and signing SHA-1:
1. Open Google Cloud Console → **APIs & Services → Credentials → Create Credentials → OAuth client ID → Android**.
2. Set Package name to `com.lumenscan.app` (or `com.lumenscan.app.debug` for debug builds).
3. Paste the SHA-1 fingerprint of the keystore used to sign the APK.
4. Ensure **Google Drive API** is enabled in the same Google Cloud project.
