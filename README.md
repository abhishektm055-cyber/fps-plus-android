<p align="center">
  <img src="docs/assets/fps-plus-logo.svg" alt="FPS + Gauge Logo" width="96" height="96" />
</p>

<h1 align="center">FPS +</h1>

<p align="center">
  Real Android gaming performance presets, live FPS/thermal telemetry, reversible Shizuku tweaks, and session analytics — with honest, measured reporting.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-00F5A0?style=flat-square" alt="License: MIT" /></a>
  <img src="https://img.shields.io/badge/Android-API%2024%E2%80%9336-00D9F5?style=flat-square" alt="Android API 24-36" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square" alt="Jetpack Compose Material 3" />
</p>

---

## Overview

**FPS +** (`com.frameboost.app`, version `1.0.0`, `versionCode 2`) is an open-source Android utility built to give players clear, reversible pre-launch adjustments and real hardware/frame-pacing telemetry rather than fake "RAM cleaner" or "10x boost" promises.

### What It Includes
- **Game Library & Per-Game Profiles**: Discovers installed games via Android's `<queries>` `MAIN`/`LAUNCHER` package visibility (without `QUERY_ALL_PACKAGES`), supports custom app additions/removals, presets (**Battery Saver**, **Balanced**, **Max Performance**), and per-game overrides (overlay toggle, Super Boost override, brightness cap, resolution scale preference).
- **Pre-Launch Optimizer (Reversible)**: Requests `ActivityManager.killBackgroundProcesses` with measured before/after RAM reporting, clears FPS +'s own cache, checks storage headroom (`<15%` low-storage warning), applies optional Do Not Disturb & brightness presets after snapshotting original values to persistent storage, and restores changed system settings on session end or crash recovery. Prompts rather than silently toggling Battery Saver or Auto-Sync.
- **Super Boost (Optional Periodic Background Cleanup)**: Runs only during active gameplay when enabled and free RAM drops below the user-configurable threshold (default `35%`). Supports Standard (`killBackgroundProcesses`) and Deep Shizuku mode (`am force-stop` on eligible user apps only), protected-app exclusions, anti-thrash restart detection, and low-gain interval backoff. Primarily useful on constrained-RAM devices.
- **Live Performance Overlay**: Lightweight draggable Jetpack Compose HUD running inside `PerformanceOverlayService` (`specialUse` foreground service) showing live SurfaceFlinger / `gfxinfo` FPS & active-burst 1% low (via Shizuku), CPU cluster frequencies, best-effort GPU load/clock, RAM usage, battery temperature, `PowerManager` thermal status, and `REC` CSV logging.
- **Shizuku Advanced Mode (Optional, Non-Root)**:
  - Reversible `0.8x` display scaling (`wm size` / `wm density`) with a mandatory **15-second visual confirmation dialog** whose auto-revert timer also runs inside the Shizuku `UserService` process so a crash cannot leave display scaling stuck.
  - Animation scale controls (`Off`, `0.5x`, `1.0x`) with snapshot/restore.
  - Automatic `:shizuku` process teardown when standalone scaling completes or the overlay session stops.
- **Reports, Charts & Session Comparison**: Automatically saves `SessionReport` history in Room (`MIGRATION_1_2`) with FPS, frame-time, battery temperature, and validated `0–100%` GPU charts, side-by-side observational comparisons, and `FileProvider` CSV export.

---

## Screenshots

Captured from the `FPS +` v1.0.0 release build (`targetSdk 36`):

| Home & Controls | Session Analytics | Compare Sessions | Reports | Onboarding |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.png" width="180" alt="FPS + Home screen" /> | <img src="docs/screenshots/session_details.png" width="180" alt="Session Analytics charts" /> | <img src="docs/screenshots/compare_sessions.png" width="180" alt="Compare Sessions view" /> | <img src="docs/screenshots/reports.png" width="180" alt="Session Reports list" /> | <img src="docs/screenshots/onboarding.png" width="180" alt="First-run Onboarding" /> |

---

## Requirements

- **Device**: Android 7.0+ (`minSdk 24`, compiled & targeting **Android 16 / API 36**).
- **Toolchain**:
  - **JDK 17** (required for AGP `8.9.1` and `:app:lintVitalAnalyzeRelease`; JDK 25+ is incompatible with bundled Android Lint bytecode parsing)
  - **Gradle 9.7.1** (via included Gradle Wrapper `./gradlew` / `.\gradlew.bat`)
  - **Android SDK Platform 36** and **Build-Tools 35 / 36**
- **Optional Runtime Integration**: [Shizuku](https://shizuku.rikka.app/) (running via Wireless Debugging or ADB) for SurfaceFlinger/gfxinfo FPS sampling, reversible `wm size` / `wm density` scaling, animation scales, and Deep `am force-stop` cleanup.

---

## Building Locally

1. Clone the repository and open the root directory in **Android Studio** (configured with **Gradle JDK 17** and **Android SDK Platform 36**), or build from the command line after setting `JAVA_HOME` and `ANDROID_HOME`:

   **Windows PowerShell:**
   ```powershell
   $env:JAVA_HOME = "C:\Path\To\jdk-17"
   $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
   ```

   **macOS / Linux:**
   ```bash
   export JAVA_HOME=/path/to/jdk-17
   export ANDROID_HOME=~/Android/Sdk
   ```

2. Run tests and build commands:

   ```bash
   ./gradlew testDebugUnitTest
   ./gradlew assembleDebug
   ./gradlew compileReleaseKotlin
   ./gradlew assembleRelease
   ./gradlew bundleRelease
   ```
   *(On Windows, use `.\gradlew.bat`.)*

### Local Release Signing (Without Exposing Credentials)

No release keystore or passwords are tracked in this repository. `app/build.gradle.kts` enables release signing automatically only when credentials are supplied locally via either:
- A gitignored `keystore.properties` file copied from [`keystore.properties.example`](keystore.properties.example), **or**
- Environment variables: `FPS_PLUS_STORE_FILE`, `FPS_PLUS_STORE_PASSWORD`, `FPS_PLUS_KEY_ALIAS`, and `FPS_PLUS_KEY_PASSWORD`.

When neither is present, `assembleRelease` and `bundleRelease` produce **unsigned** release artifacts (`app-release-unsigned.apk` and `app-release.aab`) cleanly for verification and CI.

---

## Installation & Permissions

Install the debug APK (`assembleDebug`) or a locally signed release APK (`adb install -r app-release.apk`). Every special permission is optional and explained inline during onboarding:

- **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Required to render the floating live telemetry overlay over games.
- **Modify System Settings (`WRITE_SETTINGS`)**: Optional for per-game brightness caps and thermal auto-dimming (always snapshotted and restored).
- **Do Not Disturb Access (`ACCESS_NOTIFICATION_POLICY`)**: Optional for silencing notifications during sessions (restored afterward).
- **Post Notifications (`POST_NOTIFICATIONS`)**: Required on Android 13+ to display the active foreground overlay notification and one-tap **Stop Overlay** action.
- **Shizuku Authorization**: Optional; required only for Advanced Mode features.

---

## Known Limitations (Without Root)

- **FPS visibility requires Shizuku**: Without root or Shizuku ADB-level privileges, Android isolates `SurfaceFlinger` frame timestamps of third-party apps; live FPS will honestly report `Unavailable`.
- **No hardware clock/voltage control**: Standard non-root apps cannot lock CPU/GPU frequencies, change governors, or override vendor thermal throttling or Samsung GOS / OEM schedulers.
- **Background process restrictions**: Android LMKD and OEM memory managers may restart background services automatically; freeing cached memory rarely raises FPS when sufficient free RAM is already available.
- **Vendor-dependent GPU telemetry**: Hardware GPU load and frequency sysfs paths vary across SoCs and display `Unavailable` if unreadable.
- **No guaranteed FPS gains**: FPS + provides real, reversible utilities and transparent measurements—lowering in-game graphics settings or resolution scale typically matters far more on GPU-bound games than background RAM trims.

---

## Contributing & Community

Contributions are welcome! Please review:
- [Contributing Guide](CONTRIBUTING.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
- [Security Policy](SECURITY.md)
- [Third-Party Notices](THIRD_PARTY_NOTICES.md)

Use GitHub Issues for bug reports and feature proposals, and run `./gradlew testDebugUnitTest compileReleaseKotlin assembleDebug` before opening a pull request.

---

## License

Project-owned source code and documentation are released under the [MIT License](LICENSE). Third-party libraries remain licensed under their respective licenses documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
