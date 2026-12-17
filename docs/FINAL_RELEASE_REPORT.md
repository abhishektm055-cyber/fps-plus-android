# FPS + (`v1.0.0`) — Final Production Release Report

**Release Date**: 2026-12-17  
**Application Name**: `FPS +`  
**Application ID / Namespace**: `com.frameboost.app` (preserved for upgrade & Shizuku compatibility)  
**Version**: `1.0.0` (`versionCode = 2`)  
**SDK Targets**: `compileSdk = 36`, `targetSdk = 36` (Android 16), `minSdk = 24`  
**Toolchain**: JDK `17.0.21` (Eclipse Adoptium), Gradle `9.7.1`, AGP `8.9.1`, Kotlin `2.0.21`, KSP `2.0.21-1.0.28`, Hilt `2.52`, Room `2.6.1`, Shizuku `13.1.5`  
**Target Physical Device Tested**: Samsung Galaxy A14 5G (`SM-A146B`, Exynos 1330, Mali-G68, 8 GB RAM, Android 15)

---

## 1. Branding & Launcher Icon Summary

- **Public Branding**: Updated all launcher labels (`app_name`), notification titles (`FPS + HUD Active`), Home heading, permission rationales, onboarding copy, Shizuku setup instructions, Settings limitations (`What FPS + Cannot Do Without Root`), report sharing/CSV exports, and unit test honesty assertions (`StringsHonestyAndIntentTest`) to **`FPS +`**.
- **Compatibility Preserved**: Kept `applicationId = "com.frameboost.app"`, Kotlin packages, `frameboost.db` (`MIGRATION_1_2`), `frameboost_settings` DataStore, `frameboost_reversible_state` SharedPreferences, FileProvider authority, and service/provider names untouched so existing device data and updates remain seamless.
- **Launcher Icon Assets** (crafted from the approved metallic `0–144 FPS` speedometer reference with the bottom-right sparkle watermark removed):
  - `release/v1.0.0/fps_plus_play_store_512.png` (`512x512`, `204,731 B`)
  - Adaptive foreground PNGs (`mdpi` `108px` → `xxxhdpi` `432px` inside `res/drawable-{mdpi..xxxhdpi}/ic_launcher_foreground.png`, scaled cleanly within the `66dp` safe zone)
  - Adaptive background (`res/drawable/ic_launcher_background.xml`) & Android 13+ monochrome vector (`res/drawable/ic_launcher_monochrome.xml`) wired into `mipmap-anydpi-v26/ic_launcher*.xml`
  - Legacy `ic_launcher.png` & `ic_launcher_round.png` (`mdpi` `48px` → `xxxhdpi` `192px`) for API 24–25 compatibility.
  - Visually verified on `SM-A146B` (Android 15 / One UI) in the **App Drawer** (`FPS +` label), **System App Info**, and **Recents** without mask clipping.

---

## 2. Build, Lint & Automated Test Verification

Executed against JDK 17 after final source/resource changes:

| Check | Command | Outcome | Notes |
|---|---|---|---|
| **Unit Tests** | `.\gradlew.bat --no-daemon testDebugUnitTest` | **PASSED (`171 / 171`, 0 failed, 0 skipped)** | Verified XML results in `app/build/test-results/testDebugUnitTest/` |
| **Instrumented Tests** | `.\gradlew.bat --no-daemon connectedDebugAndroidTest` | **PASSED (`13 / 13`, 0 failed, 0 skipped)** | Executed live on `SM-A146B - 15` |
| **Release Kotlin Compile** | `.\gradlew.bat --no-daemon compileReleaseKotlin` | **PASSED** | Zero compilation errors or debug-tool leaks (`DebugToolEntry` no-op in `release`) |
| **Android Lint + R8 Release APK** | `.\gradlew.bat --no-daemon assembleRelease` | **PASSED** | `lintVitalAnalyzeRelease`, `lintVitalRelease`, `minifyReleaseWithR8`, `isShrinkResources = true` enabled |
| **Release App Bundle (AAB)** | `.\gradlew.bat --no-daemon bundleRelease` | **PASSED** | Ready for Play upload signing |

---

## 3. On-Device API 36 Functional & Resource Audit (`SM-A146B`, Android 15)

The R8-minified Release APK (`targetSdk = 36`, `versionCode = 2`) was installed on `SM-A146B` via a strictly local scratch verification copy signed with the machine debug key (`app/build/outputs/apk/release/app-release-unsigned.apk` remained unmodified in `release/v1.0.0/`).

### Measured Performance & Resource Usage (PSS Only)

- **Cold Launch** (`am start -W`, `n = 1` timed after `force-stop`): `207 ms` (`TotalTime`) / `209 ms` (`WaitTime`).
- **Idle Home** (`t = 5 s` / `30 s` / `60 s`):
  - `5 s`: `59,841 KB` (`~58.4 MB`) `TOTAL PSS` (`Java Heap 7,556 KB`, `Native Heap 13,692 KB`, `TOTAL RSS 120,097 KB`).
  - `30 s`: `55,100 KB` `TOTAL PSS` (`cpu_ticks_delta = 65` ticks = `0.65 s`).
  - `60 s`: `55,247 KB` (`~53.9 MB`) `TOTAL PSS` (`Java Heap 6,892 KB`, `Native Heap 13,468 KB`, `cpu_ticks_delta = 131` ticks = `1.31 s` over `60 s`).
- **Background (`60 s`, no active session)**:
  - CPU delta: `+9` ticks (`+0.09 s` across `60 s`).
  - Active `com.frameboost.app` services: `0` (`PerformanceOverlayService` not active).
  - Active wake locks held: `0` (prior historical `WindowManager` wake-lock entries in `dumpsys power` were `DISABLED`).
- **Standalone Display Scale `0.8x` & 15s Auto-Revert**:
  - `Apply 0.8x` set `864x1926 @ 360 dpi` and showed the 15-second confirmation countdown dialog (`Keep (14s)` / `Revert Now`).
  - Waiting 18 seconds without confirming automatically reverted display metrics to `1080x2408 @ 450 dpi` AND cleanly terminated `com.frameboost.app:shizuku`.
- **Active Gameplay (`Clash Royale`, `Overlay ON`, Super Boost active)**:
  - Main process `com.frameboost.app` (`TOTAL PSS`): **`64,915 KB`** (`~63.4 MB`; `Java Heap 8,664 KB`, `Native Heap 22,612 KB`, `RSS 132,651 KB`).
  - Shizuku UserService `com.frameboost.app:shizuku` (`TOTAL PSS`): **`66,414 KB`** (`~64.9 MB`; `Java Heap 31,772 KB`, `Native Heap 3,624 KB`, `RSS 107,736 KB`).
  - **Combined Gaming PSS (`Main + Shizuku`)**: **`131,329 KB`** (`~128.3 MB`).
  - Live HUD confirmed `FPS 57.8 · 1% 12.9 · 33.5°C · 1080x2408 · SurfaceFlinger`.
  - Session teardown terminated `com.frameboost.app:shizuku` automatically and saved `SessionReport` rows into Room (`Reports` list, `Session Analytics` charts with validated `0–100%` GPU axis, and `Compare Sessions` side-by-side deltas all verified via screenshots).
- **Memory Pressure Trim Callback**: Executed `adb shell am send-trim-memory com.frameboost.app RUNNING_LOW`; process handled pressure cleanly with zero crash.

### Hardware & Compatibility Scope Notes (Honest Disclosure)

- **Physical 8 GB Phone vs. 2–3 GB Hardware**: Live hardware measurements and instrumented tests ran on a physical `SM-A146B` (Android 15, 8 GB RAM, Exynos 1330). No physical 2–3 GB RAM phone or pre-installed Android 16 / low-RAM emulator system images were present on the host workstation, so real physical low-RAM paging/LMKD behavior is **not** claimed beyond code-level `ActivityManager.isLowRamDevice` cache adaptation, `am send-trim-memory RUNNING_LOW` survival, and Room/chart decimation unit tests.
- **API Levels Verified**: `minSdk 24` compatibility relies on standard AndroidX / Material3 API guards, static Android Lint checks (`targetSdk 36`, `minSdk 24`), and Room SQLite migrations; live execution occurred on Android 15 (API 35).

---

## 4. Google Play Preparation & Data Safety Inventory

### Suggested Play Store Metadata (Honest Utility Copy)
- **Title**: `FPS +`
- **Short Description** (`79 chars`): `Real game optimization presets, live FPS/thermal HUD, and reversible tweaks.`
- **Full Description Summary**: Explains pre-launch background trims with measured RAM deltas, reversible DND/brightness/timeout snapshots, optional floating telemetry overlay, Super Boost periodic cleanup (best suited for constrained-RAM phones), and optional Shizuku `0.8x` scaling with a 15-second auto-revert safeguard. Includes explicit statement of rootless Android limitations.

### Data Safety & Privacy Summary
- **Data Collected Off-Device**: None. No analytics SDKs, ad SDKs, crash telemetry uploads, or network permissions (`INTERNET` is not requested in `AndroidManifest.xml`).
- **On-Device Storage**:
  - `frameboost.db` (Room): per-game preferences and recorded performance sessions.
  - `frameboost_settings` (DataStore) & `frameboost_reversible_state` (SharedPreferences): user preferences and pre-session brightness/DND/display snapshots (`android:allowBackup="false"`).
  - User-initiated CSV exports shared strictly when tapped by the user via Android's system share sheet (`FileProvider`).

### Play Console Permission Justifications
- `SYSTEM_ALERT_WINDOW`: User-toggled floating FPS, temperature, and resource HUD during games.
- `FOREGROUND_SERVICE_SPECIAL_USE`: Persistent overlay status notification with one-tap Stop action while the HUD is active over third-party games.
- `POST_NOTIFICATIONS`: Surfaces the foreground service controls notification on Android 13+.
- `ACCESS_NOTIFICATION_POLICY` / `WRITE_SETTINGS`: Optional, user-authorized, and automatically restored after gameplay.
- **Package Visibility**: Uses scoped `<queries>` for launchable apps (`ACTION_MAIN` + `CATEGORY_LAUNCHER`) and Shizuku; never declares `QUERY_ALL_PACKAGES`.

---

## 5. Staged Release Artifacts (`release/v1.0.0/`, gitignored)

| File | Size | SHA-256 |
|---|---:|---|
| `FPS_Plus-v1.0.0-unsigned.apk` | `2,236,678 B` | `3d152424bdb972c4229005b9456bfd1e60e9284a59b63768acb8713c095ca182` |
| `FPS_Plus-v1.0.0-unsigned.aab` | `4,654,287 B` | `d5310d058f17c602f851c4446aa1cc7a25f28a86f12e1822957f69e6abbc3a22` |
| `fps_plus_play_store_512.png` | `204,731 B` | `e4086bf317be6b61524acec7b9eaf0e2ce60571aca0720a0b495c11ea0f04b28` |
| `mapping-v1.0.0.txt` | `35,700,541 B` | `6c244b43b46fb73a8807a2667563c3fe74cdd76b0e2613499caeea76456e8eef` |

*(Also recorded in `release/v1.0.0/SHA256SUMS.txt`; debug APK size: `19,482,828 B`.)*

---

## 6. Owner-Only Actions Before Production Distribution

Because no owner-controlled production keystore exists on this workstation, the staged APK/AAB above are intentionally **unsigned** (never signed with an insecure default password):

1. Generate your private upload keystore interactively outside Git:
   ```powershell
   keytool -genkeypair -v -keystore "$env:USERPROFILE\android-keys\fps-plus-upload.jks" -keyalg RSA -keysize 2048 -validity 10000 -alias fps_plus_upload
   ```
2. Copy `keystore.properties.example` to `keystore.properties` (gitignored) with your keystore path and passwords, or supply `FPS_PLUS_STORE_FILE`, `FPS_PLUS_STORE_PASSWORD`, `FPS_PLUS_KEY_ALIAS`, and `FPS_PLUS_KEY_PASSWORD` in your shell.
3. Run `.\gradlew.bat --no-daemon assembleRelease bundleRelease` to emit the signed `app-release.apk` and `app-release.aab`.
4. Back up the `.jks` keystore offline and record its `apksigner verify --print-certs` SHA-256 fingerprint.
5. In Google Play Console: opt into **Play App Signing** using this upload key, upload `app-release.aab` (`mapping.txt` for deobfuscation), attach `fps_plus_play_store_512.png`, complete App Content declarations (Special-Use FGS + Data Safety), and host your public Privacy Policy URL.
