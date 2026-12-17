# FrameBoost — Final Release APK Performance Validation

**Benchmark Date**: 2026-12-17  
**Git Branch**: `resource-efficiency` (HEAD `34242c4`, `master` untouched at `7a90459`)  
**Target Device**: Samsung Galaxy A14 5G (`SM-A146B`), Exynos 1330, Mali-G68, 8 GB RAM (`MemTotal: 7,641,348 kB`), Android 15 (USB ADB test device)  
**Display Configuration**: Native `1080x2408` @ `450 dpi`  
**Build Environment**: JDK 17 (`Eclipse Adoptium jdk-17.0.21.10002-hotspot`), Gradle 9.7.1, AGP 8.7.3

---

## 1. Executive Summary (Debug vs. R8-Minified Release)

| Metric | Debug APK (`19,306,732 B`) | Release APK (`app-release-benchmark.apk`, `1,865,217 B`) | Delta (Release vs Debug) |
|---|---:|---:|---:|
| **Cold launch duration** (`am start -W`, median `n=3`) | `918 ms` (`TotalTime`) / `923 ms` (`WaitTime`) | **`204 ms`** (`TotalTime`) / `208 ms` (`WaitTime`) | **-77.8% (`4.50x` faster)** |
| **Idle PSS** (Home @ `120 s`) | `133,464 KB` (`~130.3 MB`) | **`55,180 KB` (`~53.9 MB`)** | **-58.7% (`-78,284 KB`)** |
| **Navigation PSS** (Peak after Settings / Return Home) | `216,629 KB` / `166,225 KB` | **`144,422 KB` / `88,180 KB`** | **-33.3% / -47.0%** |
| **Background PSS** (`180 s`, no gaming session) | `128,613 KB` (`SwapPss: 127 KB`) | **`34,600 KB` (`SwapPss: 25,248 KB`)** | **-73.1% (`-94,013 KB`)** |
| **Gaming main-process PSS** (Clash Royale @ `180 s`, D1 / D2) | `152,623 KB` / `141,869 KB` | **`70,362 KB` / `70,498 KB`** | **-53.9% / -50.3%** |
| **Gaming Shizuku PSS** (`com.frameboost.app:shizuku` @ `180 s`, D1 / D2) | `121,498 KB` / `121,821 KB` | **`62,953 KB` / `63,497 KB`** | **-48.2% / -47.9%** |
| **Combined gaming PSS** (`Main PSS + Shizuku PSS` @ `180 s`, D1 / D2) | `274,121 KB` / `263,690 KB` | **`133,315 KB` / `133,995 KB`** | **-51.4% / -49.2%** |
| **Idle CPU time** (`t = 5 s` → `t = 125 s`, `115 s` window / `0→120 s` total) | `+4.60 s` delta (`8.91 s` total, `ps TIME 00:00:08`) | **`+3.14 s` delta (`4.04 s` total, `ps TIME 00:00:04`)** | **-31.7% idle delta / -54.7% total from launch** |
| **Gaming CPU time** (`+10 s` → `+180 s`, `170 s` window, D1 / D2 Main + Shizuku) | `15.34 s + 4.89 s` / `15.45 s + 4.95 s` | **`9.63 s + 3.49 s` / `9.18 s + 3.52 s`** | **-35.1% (D1) / -37.7% (D2) combined CPU** |
| **APK size** (`unsigned` / `benchmark-signed`) | `19,306,732 B` (`~18.41 MiB`) | `1,850,894 B` unsigned / `1,865,217 B` signed | **-90.4% unsigned (-90.3% signed)** |

> [!NOTE]
> All PSS figures above are **PSS only** (`dumpsys meminfo TOTAL PSS`); RSS values are reported separately in detailed tables below and are never combined with PSS. Release `app-release-benchmark.apk` was signed strictly locally in scratch storage (`$env:TEMP`/artifact scratch outside Git) with the existing Android debug keystore (`androiddebugkey`) solely to permit an in-place `adb install -r` over Debug while preserving existing Room and DataStore data. It is **not** a production distribution signature.

---

## 2. Signing Certificate & App-Data Preservation Verification

- **Installed Debug APK (`com.frameboost.app` v1.0.0, `versionCode=1`, `minSdk=24`, `targetSdk=34`)**:
  - Signer DN: `C=US, O=Android, CN=Android Debug`
  - SHA-256: `c7cf840e106a1c717117854cc940c915abc9599f81907d8da0a342bf7bb58a8b`
  - SHA-1: `c99f93a074109a395848e3249e7a111f74bc55a3`
- **Project `app-debug.apk` & Local `~/.android/debug.keystore` (`androiddebugkey`)**:
  - SHA-256: `C7:CF:84:0E:10:6A:1C:71:71:17:85:4C:C9:40:C9:15:AB:C9:59:9F:81:90:7D:8D:A0:A3:42:BF:7B:B5:8A:8B` (exact match)
- **Benchmark-Signed Release APK (`app-release-benchmark.apk`, signed via `build-tools\34.0.0\apksigner.bat`)**:
  - APK Signature Scheme v2: `true`, APK Signature Scheme v3: `true`
  - SHA-256: `c7cf840e106a1c717117854cc940c915abc9599f81907d8da0a342bf7bb58a8b` (exact match)
- **In-Place Installation Result**: `adb install -r` (`Performing Streamed Install: Success`). Existing Room `SessionReport` entries recorded during the Debug benchmark (`Dec 17, 14:18` and `Dec 17, 14:27`), DataStore onboarding state, and Shizuku authorization survived the Debug → Release update intact without clearing data or uninstalling.

---

## 3. Release Build & R8 Configuration Audit

Verified against `app/build.gradle.kts`, `app/proguard-rules.pro`, and `app/src/main/AndroidManifest.xml`:
- `isMinifyEnabled = true` and `isShrinkResources = true` enabled on `release` buildType.
- Android Lint (`lintVitalAnalyzeRelease`, `lintVitalRelease`) ran enabled and passed during `.\gradlew.bat --no-daemon assembleRelease`.
- ProGuard/R8 keep rules verified for Room (`RoomDatabase`, `@Entity`, `@Dao`, `SupportSQLiteQuery`), Hilt/Dagger (`dagger.hilt.**`, `hilt_aggregated_deps.**`, `ViewModel` `<init>`, `@Inject`, `*_HiltModules*`, `*_Factory`, `*_MembersInjector`), Shizuku 13.1.5 (`rikka.shizuku.**`, `moe.shizuku.server.**`, `com.frameboost.app.shizuku.**`, `*UserService*`), and Coroutines (`MainDispatcherFactory`, `CoroutineExceptionHandler`).
- Manifest declarations verified: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `PerformanceOverlayService` (`foregroundServiceType="specialUse"` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`), `rikka.shizuku.ShizukuProvider`, and `FileProvider`.

---

## 4. Detailed Benchmark Results (`SM-A146B`, Native `1080x2408 @ 450 dpi`)

### Device Environment Notes
- **Debug run start**: Battery `75%`, Temp `30.0°C`, `USB powered: true`, Charging (`status: 2`). End of Debug D2: `78%`, `30.1°C`.
- **Release run start**: Battery `78%`, Temp `30.2°C`, `USB powered: true`, Charging (`status: 2`). End of Release D2: `80%`, `31.0°C` battery (`30.8°C` reported peak).
- CPU % distinction:
  - **`/proc/<pid>/stat` delta**: exact OS user+kernel CPU time (`utime + stime`, `CLK_TCK = 100`) accumulated inside the measurement window.
  - **`ps -o %CPU`**: process-lifetime average (`total CPU time / elapsed wall time`).
  - **`top -b -n 2 -d 1`**: 1-second instantaneous sample reported in Android multi-core scale (`800%` max across 8 cores).

### Cold Launch (`am start -W`, `n = 3`)

| Run | Debug `TotalTime` / `WaitTime` | Release `TotalTime` / `WaitTime` |
|---|---:|---:|
| Run #1 | `912 ms` / `920 ms` | `203 ms` / `207 ms` |
| Run #2 | `973 ms` / `994 ms` | `212 ms` / `215 ms` |
| Run #3 | `918 ms` / `923 ms` | `204 ms` / `208 ms` |
| **Median** | **`918 ms` / `923 ms`** | **`204 ms` / `208 ms`** |

### Scenario A — Cold Launch & Idle on Home (`n = 1` timed series)

| Timepoint | Build | Main `TOTAL PSS` | Java Heap PSS | Native Heap PSS | Code PSS | `.dex mmap` PSS | `TOTAL RSS` | Cumul. CPU (`stat`) | `ps %CPU` / `top 1s` |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|
| **5 s** | Debug | `140,571 KB` | `16,444 KB` | `13,824 KB` | `72,576 KB` | `60,599 KB` | `207,377 KB` | `4.32 s` (`432`) | `61.7%` / `9.0%` |
| **5 s** | Release | **`60,353 KB`** | `8,084 KB` | `16,060 KB` | `8,756 KB` | `2,939 KB` | `123,345 KB` | `0.90 s` (`90`) | `14.9%` / `10.0%` |
| **30 s** | Debug | `131,786 KB` | `14,080 KB` | `13,092 KB` | `63,324 KB` | `60,599 KB` | `202,013 KB` | `+0.99 s` (`5.30 s`) | `16.5%` / `12.0%` |
| **30 s** | Release | **`57,088 KB`** | `7,080 KB` | `16,160 KB` | `3,252 KB` | `2,967 KB` | `122,405 KB` | `+0.75 s` (`1.65 s`) | `5.3%` / `1.0%` |
| **60 s** | Debug | `132,231 KB` | `14,324 KB` | `13,196 KB` | `63,332 KB` | `60,599 KB` | `202,637 KB` | `+2.24 s` (`6.55 s`) | `10.5%` / `14.0%` |
| **60 s** | Release | **`57,332 KB`** | `7,216 KB` | `16,268 KB` | `3,264 KB` | `2,975 KB` | `122,981 KB` | `+1.52 s` (`2.42 s`) | `3.9%` / `12.0%` |
| **120 s** | Debug | `133,464 KB` | `15,368 KB` | `13,196 KB` | `63,348 KB` | `60,599 KB` | `204,045 KB` | `+4.60 s` (`8.91 s`) | `7.3%` / `4.0%` |
| **120 s** | Release | **`55,180 KB`** | `8,160 KB` | `13,004 KB` | `3,284 KB` | `2,991 KB` | `121,125 KB` | `+3.14 s` (`4.04 s`) | `3.3%` / `8.0%` |

Both Debug and Release maintained **0 `:shizuku` processes** throughout idle Home.

### Scenario B — Navigation (`Home → Games → Game Details → Back → Reports → Settings → Home`)

| Checkpoint | Build | Main `TOTAL PSS` | Java Heap PSS | Native Heap PSS | Graphics PSS | `TOTAL RSS` |
|---|---|---:|---:|---:|---:|---:|
| After `Settings` | Debug | `216,629 KB` | `21,128 KB` | `24,836 KB` | `71,289 KB` | `291,309 KB` |
| After `Settings` | Release | **`144,422 KB`** | `14,804 KB` | `34,328 KB` | `71,313 KB` | `215,021 KB` |
| After returning `Home` | Debug | `166,225 KB` | `16,592 KB` | `20,004 KB` | `39,237 KB` | `241,997 KB` |
| After returning `Home` | Release | **`88,180 KB`** | `9,056 KB` | `23,384 KB` | `39,253 KB` | `156,977 KB` |

### Scenario C — Background (`180 s` without active gaming)

| Build | Main `TOTAL PSS` | `SwapPss` | `TOTAL RSS` | CPU delta (`180 s`) | `ps %CPU` / `top 1s` | `:shizuku` | Services / Wake locks / Alarms / Jobs |
|---|---:|---:|---:|---:|---:|---:|---|
| Debug | `128,613 KB` | `127 KB` | `204,980 KB` | **`+0.36 s`** | `4.1%` / `0.0%` | `0` | None / None / None / `TopAppTimer NOT active` |
| Release | **`34,600 KB`** | `25,248 KB` | `78,732 KB` | **`+0.11 s`** | `2.1%` / `0.0%` | `0` | None / None / None / `TopAppTimer NOT active` |

### Scenario D — Active Gaming (`Clash Royale`, `180 s` each, `PSS Only`)

#### D1: Overlay ON, Super Boost OFF

| Time | Build | Main PSS | Shizuku PSS | Combined PSS | Main `RSS` / Shizuku `RSS` | Main CPU Δ / `top` | Shizuku CPU Δ / `top` |
|---|---|---:|---:|---:|---:|---:|---:|
| **10 s** | Debug | `163,256 KB` | `125,013 KB` | `288,269 KB` | `242,317` / `167,092 KB` | `0 s` / `26.0%` | `0 s` / `2.0%` |
| **10 s** | Release | `83,869 KB` | `63,591 KB` | **`147,460 KB`** | `150,365` / `106,396 KB` | `0 s` / `8.0%` | `0 s` / `3.0%` |
| **60 s** | Debug | `150,732 KB` | `126,764 KB` | `277,496 KB` | `229,885` / `168,872 KB` | `+5.03 s` / `20.0%` | `+1.41 s` / `6.0%` |
| **60 s** | Release | `66,485 KB` | `66,490 KB` | **`132,975 KB`** | `133,445` / `109,348 KB` | `+2.89 s` / `11.0%` | `+1.02 s` / `0.0%` |
| **120 s** | Debug | `150,534 KB` | `132,206 KB` | `282,740 KB` | `229,733` / `174,340 KB` | `+10.35 s` / `9.0%` | `+3.14 s` / `4.0%` |
| **120 s** | Release | `67,754 KB` | `72,590 KB` | **`140,344 KB`** | `135,249` / `115,492 KB` | `+6.34 s` / `5.0%` | `+2.23 s` / `1.0%` |
| **180 s** | Debug | `152,623 KB` | `121,498 KB` | `274,121 KB` | `231,929` / `163,676 KB` | `+15.34 s` / `4.0%` | `+4.89 s` / `1.0%` |
| **180 s** | Release | `70,362 KB` | `62,953 KB` | **`133,315 KB`** | `138,053` / `106,064 KB` | `+9.63 s` / `5.0%` | `+3.49 s` / `1.0%` |

- **D1 Telemetry Recorded in `SessionReport`**:
  - **Debug**: `3m 7s`, `96 samples`, Avg FPS **`59.7`**, 1% Low **`51.2`** (`40.1–60.4`), GPU **`71.7%` avg / `95.0%` peak**, Temp **`30.0–30.1°C`**.
  - **Release**: `3m 8s`, `100 FPS / 102 temp & GPU samples`, Avg FPS **`59.6`**, 1% Low **`49.2`** (`50.2–60.6` range), GPU **`71.6%` avg / `100.0%` peak**, Temp **`30.2–30.3°C`**.

#### D2: Overlay ON, Super Boost ON

| Time | Build | Main PSS | Shizuku PSS | Combined PSS | Main `RSS` / Shizuku `RSS` | Main CPU Δ / `top` | Shizuku CPU Δ / `top` |
|---|---|---:|---:|---:|---:|---:|---:|
| **10 s** | Debug | `147,946 KB` | `125,013 KB` | `272,959 KB` | `219,803` / `166,928 KB` | `0 s` / `13.0%` | `0 s` / `3.0%` |
| **10 s** | Release | `90,619 KB` | `63,507 KB` | **`154,126 KB`** | `160,383` / `106,380 KB` | `0 s` / `7.0%` | `0 s` / `4.0%` |
| **60 s** | Debug | `141,253 KB` | `126,911 KB` | `268,164 KB` | `214,703` / `168,828 KB` | `+4.53 s` / `16.0%` | `+1.43 s` / `1.0%` |
| **60 s** | Release | `70,494 KB` | `66,999 KB` | **`137,493 KB`** | `140,171` / `109,804 KB` | `+2.54 s` / `2.0%` | `+1.03 s` / `2.0%` |
| **120 s** | Debug | `144,856 KB` | `132,371 KB` | `277,227 KB` | `218,367` / `174,316 KB` | `+10.04 s` / `9.0%` | `+3.17 s` / `3.0%` |
| **120 s** | Release | `72,100 KB` | `73,141 KB` | **`145,241 KB`** | `141,795` / `115,988 KB` | `+5.80 s` / `4.0%` | `+2.21 s` / `3.0%` |
| **180 s** | Debug | `141,869 KB` | `121,821 KB` | `263,690 KB` | `215,519` / `163,800 KB` | `+15.45 s` / `4.0%` | `+4.95 s` / `2.0%` |
| **180 s** | Release | `70,498 KB` | `63,497 KB` | **`133,995 KB`** | `140,283` / `106,504 KB` | `+9.18 s` / `6.0%` | `+3.52 s` / `4.0%` |

- **D2 Telemetry Recorded in `SessionReport`**:
  - **Debug**: `3m 7s`, `96 samples`, Avg FPS **`59.4`**, 1% Low **`49.3`** (`32.1–60.1`), GPU **`76.4%` avg / `100.0%` peak**, Temp **`30.0–30.1°C`**, Super Boost **`3 cycles · 0 stopped · 0 MB`** (device RAM free stayed >35% threshold).
  - **Release**: `3m 8s`, `101 FPS / 102 temp & GPU samples`, Avg FPS **`59.4`**, 1% Low **`48.0`** (`43.1–60.1`), GPU **`80.1%` avg / `100.0%` peak**, Temp **`30.3–30.8°C`**, Super Boost **`4 cycles · 0 stopped · 0 MB`**.

### Scenario E — Teardown Verification (After Gaming D1 & D2)

- Overlay window removed and `PerformanceOverlayService` stopped (`dumpsys activity services com.frameboost.app` → `(nothing)`).
- Super Boost scheduler stopped cleanly with `PerformanceOverlayService`.
- `com.frameboost.app:shizuku` UserService exited (`SHIZUKU_AFTER_STOP=0`, reclaiming `~63 MB` Release / `~121 MB` Debug PSS).
- `SessionReport` persisted cleanly to Room and appeared immediately in `Reports`.
- Zero active wake locks or background jobs remained (`TopAppTimer NOT active`).
- **Standalone observation**: When invoking `Apply 0.8x` on Home *without* running the overlay, the 15-second auto-revert restored `1080x2408 @ 450 dpi` cleanly, though `ShizukuTweaksController` does not unbind `:shizuku` automatically until an overlay session tears down (expected only if `:shizuku` was left idle after manual resolution testing outside a gaming session).

---

## 5. R8 Functional Equivalence Checklist (Verified on Device)

- [x] **Home navigation & live telemetry** — Verified on `SM-A146B`
- [x] **Game library discovery (`InstalledGameDetector`)** — Verified (`Chess`, `Clash of Clans`, `Clash Royale`, `Ludo King`, `Minecraft`)
- [x] **Per-game profiles & Game Details** — Verified `Clash Royale` details screen, profile selection (`Balanced` ↔ `Max Performance`), and per-game override UI
- [x] **Game launching & pre-launch optimizer** — Verified launching `Clash Royale` from Home
- [x] **Super Boost scheduler** — Verified active cycling (`4 cycles`) and threshold skipping (`>35%` free RAM) under R8
- [x] **Shizuku permissions & UserService (`IShizukuShellService`)** — Verified AIDL execution & process teardown under R8
- [x] **Live FPS, 1% low, CPU, GPU, & thermal telemetry** — Verified identical SurfaceFlinger/sysfs accuracy (`59.4–59.6 FPS`)
- [x] **Floating overlay (`specialUse` foreground service)** — Verified rendering & stop teardown under R8
- [x] **Resolution scaling & 15-second auto-revert** — Verified `864x1926 @ 360 dpi` applied and automatically reverted to `1080x2408 @ 450 dpi` after 15 s under R8
- [x] **Room persistence & Debug → Release upgrade preservation** — Verified prior Debug sessions preserved after `install -r` + new Release sessions saved
- [x] **Reports charts & Session Comparison (`Compare Now`)** — Verified side-by-side comparison (`Observational Comparison`) under R8
- [x] **CSV export (`FileProvider`)** — Verified `Export All CSV` opened system sharesheet (`com.android.intentresolver/.ChooserActivityLauncher`)
- [x] **Settings & Hilt navigation** — Verified `Settings` screen and back-stack transitions under R8

No R8-only crashes, missing classes, or reflection failures were observed.

---

## 6. Test Suite Status (`resource-efficiency` @ `34242c4`)

- **Unit Tests (`.\gradlew.bat --no-daemon testDebugUnitTest`)**: **166 / 166 passed** (`0 failed, 0 skipped`)
- **Instrumented Tests (`.\gradlew.bat --no-daemon connectedDebugAndroidTest` on `SM-A146B`)**: **13 / 13 passed** (`0 failed, 0 skipped`)
- **Release Compilation & Lint (`.\gradlew.bat --no-daemon assembleRelease`)**: Passed (`lintVitalAnalyzeRelease`, `minifyReleaseWithR8`, `shrinkReleaseRes`)

---

## 7. Known Scope Limits & Assumptions

- Idle 5–120 s, Navigation, Background 180 s, and Gaming D1/D2 runs were `n = 1` full timed captures per build (`n = 3` for cold launch); thermal starting points differed slightly (`30.0°C` Debug start vs `30.2°C` Release start, USB charging `75%→78%` vs `78%→80%`).
- Low-RAM device adaptation (`2–3 GB RAM`) was tested via unit tests and `am send-trim-memory RUNNING_LOW` on the 8 GB `SM-A146B` (`-14.7 MB PSS` observed previously); no physical `2–3 GB` phone or local Android emulator system image was available on this host.
