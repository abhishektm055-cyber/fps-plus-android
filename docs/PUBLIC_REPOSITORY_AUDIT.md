# FPS + (`v1.0.0`) — Public Repository Security, Licensing & Publication Audit

**Audit Date**: 2026-12-17  
**Application**: **FPS +** (`com.frameboost.app`, version `1.0.0`, `versionCode = 2`)  
**Target Public Repository Name**: `fps-plus-android`  
**Internal Source Repository**: Original workspace repository (original history preserved intact, including `469e113` and `v1.0.0-rc1` at `cc88711`)  
**Sanitized Public Export Staging Repository**: `public-export/fps-plus-android` (gitignored locally; clean single-commit history ready for owner publication once blockers below are resolved)

---

## 1. Publication Status & Unresolved Blockers (Push Intentionally Stopped)

**The repository has NOT been pushed to GitHub.** Public push was stopped for two verifiable reasons:

1. **Speedometer Icon Asset Provenance Unresolved**:
   - The raster launcher icon layers on the internal release APK (`app/src/main/res/drawable-*/ic_launcher_foreground.png`, `app/src/main/res/mipmap-*/ic_launcher*.png`, and `release/v1.0.0/fps_plus_play_store_512.png`) were generated from a user-supplied image containing a bottom-right Gemini AI sparkle watermark without documented MIT-compatible redistribution rights.
   - To avoid modifying the internal production APK while complying with open-source licensing rules:
     - Internal repository retains the existing APK & raster assets untouched.
     - Sanitized public export (`public-export/fps-plus-android`) **excludes** those raster PNGs and uses an original MIT-licensed VectorDrawable speedometer (`ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `ic_launcher_monochrome.xml`, `mipmap-anydpi/`), paired with `docs/assets/fps-plus-logo.svg`.
     - Owner must either confirm redistribution rights for the supplied raster speedometer artwork before re-adding it or keep the MIT VectorDrawable icon in public releases.
2. **GitHub CLI / Remote Not Configured**:
   - `git remote -v` on this machine was empty, and GitHub CLI (`gh`) is not installed or authenticated on this workstation (`gh NOT installed`). Exact owner commands to create and push the repository are provided in Section 8.

---

## 2. License & Copyright Attribution

- Added root [LICENSE](LICENSE) with the standard **MIT License** text:
  - Copyright notice: `Copyright (c) 2026 FPS + contributors`
- Applies strictly to original project-owned source code, documentation, and project-created assets (`docs/assets/fps-plus-logo.svg`, VectorDrawable assets, `docs/screenshots/*.png`).
- Third-party dependencies, Android OS APIs, and the external Shizuku app (`moe.shizuku.privileged.api`) remain governed by their respective copyright holders and licenses.

---

## 3. Git History & Secret Scan Audit

### Tools Executed
- `gitleaks` was not installed on this workstation; instead, a full-history scanner (`scan_git_history.py`) inspected **all commit metadata** and **every reachable Git object blob** (`272` blobs across all `7` historical commits in the internal repository, plus `218` blobs in the sanitized `public-export/fps-plus-android` repository).
- Checked patterns: PEM private keys, GitHub/AWS/GCP/JWT tokens, password assignments, `RZCWA001T6P` serial number, Windows/Unix home paths (`abhis`), email addresses, private IPv4 ranges, `.apk`/`.aab`/`.jks`/`.keystore`/`keystore.properties`/`local.properties` filenames, raw `dumpsys`/`diagnostics/` captures, and installed third-party app dumps.

### Findings in Original Internal History (`469e113` & Prior Commits)
- **Zero exposed secrets or signing keys**: No API keys, OAuth tokens, PEM private keys, `.jks`/`.keystore` binaries, `local.properties`, or real `keystore.properties` were committed in any historical blob. (`password` matches were limited to placeholder strings in `keystore.properties.example`, `README.md`, and property lookup helpers in `app/build.gradle.kts`.)
- **Sensitive / Private Items Found & Action Taken**:
  1. **`diagnostics/` (16 files introduced in `7a90459`)**: Raw Samsung `dumpsys thermalservice`, `gfxinfo`, `SurfaceFlinger`, and 5-minute session CSV captures (`sf_*`, `gfx_*`, `thermal_*`, `*.csv`). Removed from `HEAD` via `git rm` and **completely excluded** from `public-export/fps-plus-android` history.
  2. **`artifacts/ui-review/*.png` (6 files introduced in `7a90459`)**: Legacy pre-rebrand screenshots displaying unrelated installed third-party apps on the developer's phone. Removed from `HEAD` via `git rm` and replaced with clean `FPS +` v1.0.0 screenshots in `docs/screenshots/` (`home.png`, `onboarding.png`, `reports.png`, `session_details.png`, `compare_sessions.png`).
  3. **Device ADB Serial (`RZCWA001T6P`)**: Found in `docs/FINAL_RELEASE_PERFORMANCE_VALIDATION.md` (commit `d73d377`) and `docs/FINAL_RELEASE_REPORT.md` (commit `3143fa3`). Redacted from tracked docs and scrubbed from `public-export/fps-plus-android`.
  4. **Local Windows Path (`C:\Users\<user>\Desktop\FPS`)**: Found in early `README.md` (commit `3143fa3`). Replaced with generic build instructions and scrubbed from `public-export/fps-plus-android`.
  5. **Personal Commit Author Email**: Original local commits recorded a personal email address in Git author metadata. Original internal history was preserved untouched (`master`, `v1.0.0-rc1`); `public-export/fps-plus-android` was initialized with non-personal commit metadata (`FPS + Contributors`), and the owner should configure their preferred GitHub noreply address before pushing.

### Verification Scan of Sanitized Public Export (`public-export/fps-plus-android`)
- `phone_serial_RZCWA`: `0` matches
- `windows_user_path` / `unix_user_path` / `username_abhis`: `0` matches
- `private_key_header` / `github_token` / `aws_access_key` / `google_api_key` / `bearer_or_jwt`: `0` matches
- `email_address` in tracked files: `0` matches
- `diagnostics/` & `artifacts/` blobs in history: `0` files

---

## 4. `.gitignore` & Tracked Artifact Verification

Updated [`.gitignore`](.gitignore) to exclude:
- `.gradle/`, `.kotlin/`, `build/`, `**/build/`
- `local.properties`, `keystore.properties`, `*.apk`, `*.ap_`, `*.aab`, `*.dex`, `*.class`
- `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `*.pem`, `*.key`, `mapping*.txt`
- `.idea/`, `captures/`, `.externalNativeBuild/`, `.cxx/`, `*.hprof`
- `release/`, `diagnostics/`, `artifacts/`, `benchmark/`, `scratch/`, `public-export/`, `*.log`, `*.tmp`, `*.bak`

Verified exclusions with `git check-ignore -v` across `local.properties`, `keystore.properties`, `release/FPS_Plus-v1.0.0-unsigned.apk`, `app/build/outputs/apk/release/app-release-unsigned.apk`, `app/build/outputs/mapping/release/mapping.txt`, `diagnostics/test.txt`, `artifacts/test.png`, and `.gradle/test`. Room schemas under `app/schemas/` remain tracked as required.

---

## 5. Third-Party Dependency & Asset Inventory

Full resolved dependency tree exported via `.\gradlew.bat --no-daemon :app:dependencies --configuration releaseRuntimeClasspath` (`134` resolved runtime coordinates) and documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md):
- **Apache License 2.0**: AndroidX (`core-ktx`, `activity-compose`, `lifecycle-*`, `navigation-compose`, `room-*`, `datastore-*`, `hilt-navigation-compose`), Jetpack Compose BOM `2024.10.01`, Kotlin `2.0.21`, Coroutines `1.9.0`, Serialization `1.6.3`, Hilt/Dagger `2.52`, Shizuku API/Provider `13.1.5`, Okio `3.4.0`, Guava ListenableFuture `1.0`, AGP `8.9.1`, KSP `2.0.21-1.0.28`, Gradle `9.7.1`.
- **EPL-2.0 / BSD-3-Clause**: `jakarta.inject:jakarta.inject-api:2.0.1`
- **EPL-1.0 (test-only)**: `junit:junit:4.13.2`
- **Fonts & Charts**: System `SansSerif`/`Monospace` only; custom Compose `Canvas` charts (`TelemetryCharts.kt`); zero external chart or bundled font assets.

---

## 6. Open-Source Community Files & CI/Security Workflows Created

- [LICENSE](LICENSE) (MIT)
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- [README.md](README.md) (with project-owned SVG logo [docs/assets/fps-plus-logo.svg](docs/assets/fps-plus-logo.svg) and 5 verified app screenshots in `docs/screenshots/`)
- [CONTRIBUTING.md](CONTRIBUTING.md)
- [SECURITY.md](SECURITY.md) (directing reporters to GitHub Private Vulnerability Reporting; no fabricated emails)
- [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) (Contributor Covenant v2.1)
- [`.github/ISSUE_TEMPLATE/bug_report.yml`](.github/ISSUE_TEMPLATE/bug_report.yml)
- [`.github/ISSUE_TEMPLATE/feature_request.yml`](.github/ISSUE_TEMPLATE/feature_request.yml)
- [`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md)
- [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) (JDK 17, SDK 36, `testDebugUnitTest`, `assembleDebug`, `compileReleaseKotlin`, unsigned `assembleRelease`, minimal `contents: read` permissions, artifact upload)
- [`.github/workflows/codeql.yml`](.github/workflows/codeql.yml) (`java-kotlin` CodeQL analysis)
- [`.github/dependabot.yml`](.github/dependabot.yml) (weekly `gradle` and `github-actions` updates)

---

## 7. Build Verification on Sanitized Export

Executed inside `public-export/fps-plus-android` after excluding unverified raster icon PNGs (`testDebugUnitTest assembleDebug compileReleaseKotlin assembleRelease`):
- `testDebugUnitTest`: **Passed** (`171 / 171`, `0` failures, `0` skipped)
- `assembleDebug`: **Passed**
- `compileReleaseKotlin`: **Passed**
- `lintVitalRelease` & `assembleRelease`: **Passed** (unsigned R8 APK)

---

## 8. Owner Next Steps to Publish on GitHub

Once you confirm icon asset licensing (keep the MIT VectorDrawable icon currently in `public-export/fps-plus-android`, or verify redistribution rights for the custom speedometer image) and authenticate GitHub CLI (`gh auth login`):

```powershell
# 1. Verify or set your preferred public Git commit identity inside the sanitized export
cd C:\Users\<your-user>\Desktop\FPS\public-export\fps-plus-android
git config user.name "<your-github-username>"
git config user.email "<id>+<your-github-username>@users.noreply.github.com"
git commit --amend --reset-author --no-edit
git tag -fa v1.0.0 -m "FPS + v1.0.0 open-source release"

# 2. Create the public GitHub repository (if it does not exist yet) and push master + v1.0.0 only
gh repo create fps-plus-android --public --description "FPS + is an open-source Android gaming performance utility featuring live FPS monitoring, performance profiles, adaptive background management, thermal monitoring, Shizuku-powered advanced controls and session analytics." --source . --remote origin --push
git push origin refs/tags/v1.0.0

# 3. Configure topics & security features on GitHub
gh repo edit --add-topic android,kotlin,jetpack-compose,gaming,fps-monitor,android-performance,shizuku,game-optimization --enable-issues=true
```

After creation, enable **Private vulnerability reporting**, **Dependabot alerts**, **Secret scanning**, and **Push protection** in the repository's GitHub **Settings -> Security** panel.
