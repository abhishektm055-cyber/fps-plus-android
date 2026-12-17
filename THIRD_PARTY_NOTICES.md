# Third-Party Notices

Original **FPS +** source code, documentation, and project-owned resources are licensed under the [MIT License](LICENSE).

Third-party libraries, SDKs, and runtime dependencies bundled or used to build FPS + remain the property of their respective copyright holders and are governed by their own licenses. Nothing in `LICENSE` alters or replaces the license terms of any third-party component.

> **Important Scope Note**: Android OS, Google Play services / AOSP components, and the third-party Shizuku application/service (`moe.shizuku.privileged.api`) are independent external software not owned by or affiliated with FPS +. Launcher icons derived from externally supplied/AI-generated imagery are noted separately in [docs/PUBLIC_REPOSITORY_AUDIT.md](docs/PUBLIC_REPOSITORY_AUDIT.md).

---

## Resolved Release Runtime & Build Dependencies

Verified via `.\gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath` on `AGP 8.9.1` / `Gradle 9.7.1`.

### 1. AndroidX & Jetpack Compose
- **Libraries**:
  - `androidx.activity:activity`, `activity-compose`, `activity-ktx` (`1.9.3`)
  - `androidx.annotation:annotation`, `annotation-jvm` (`1.8.1`), `annotation-experimental` (`1.4.1`)
  - `androidx.arch.core:core-common`, `core-runtime` (`2.2.0`)
  - `androidx.collection:collection`, `collection-jvm`, `collection-ktx` (`1.4.4`)
  - `androidx.compose:compose-bom` (`2024.10.01`): `animation` / `animation-core`, `foundation` / `foundation-layout`, `material3` (`1.3.1`), `material-icons-core` / `material-icons-extended` / `material-ripple`, `runtime` / `runtime-saveable`, `ui` / `ui-geometry` / `ui-graphics` / `ui-text` / `ui-tooling-preview` / `ui-unit` / `ui-util` (`1.7.5`)
  - `androidx.concurrent:concurrent-futures` (`1.1.0`)
  - `androidx.core:core`, `core-ktx` (`1.13.1`)
  - `androidx.datastore:datastore`, `datastore-core`, `datastore-core-okio`, `datastore-preferences`, `datastore-preferences-core` (`1.1.1`)
  - `androidx.graphics:graphics-path` (`1.0.1`)
  - `androidx.hilt:hilt-navigation`, `hilt-navigation-compose` (`1.2.0`)
  - `androidx.lifecycle:lifecycle-common`, `lifecycle-livedata*`, `lifecycle-process`, `lifecycle-runtime*`, `lifecycle-service`, `lifecycle-viewmodel*` (`2.8.7`)
  - `androidx.navigation:navigation-common*`, `navigation-compose`, `navigation-runtime*` (`2.8.2`)
  - `androidx.profileinstaller:profileinstaller` (`1.3.1`)
  - `androidx.room:room-common`, `room-ktx`, `room-runtime` (`2.6.1`)
  - `androidx.savedstate:savedstate`, `savedstate-ktx` (`1.2.1`)
  - `androidx.sqlite:sqlite`, `sqlite-framework` (`2.4.0`)
  - Additional transitive support modules (`autofill:1.0.0`, `customview:1.0.0`, `customview-poolingcontainer:1.0.0`, `emoji2:1.3.0`, `fragment:1.5.1`, `interpolator:1.0.0`, `loader:1.0.0`, `startup-runtime:1.1.1`, `tracing:1.0.0`, `versionedparcelable:1.1.1`, `viewpager:1.0.0`)
- **Copyright**: Copyright (c) The Android Open Source Project (Google LLC)
- **License**: **Apache License 2.0** (`https://www.apache.org/licenses/LICENSE-2.0`)

### 2. Kotlin Standard Library & JetBrains Libraries
- **Libraries**:
  - `org.jetbrains.kotlin:kotlin-stdlib`, `kotlin-stdlib-common` (`2.0.21`), `kotlin-stdlib-jdk7`, `kotlin-stdlib-jdk8` (`1.8.22`), `kotlin-android-extensions-runtime`, `kotlin-parcelize-runtime` (`1.9.22`)
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android`, `kotlinx-coroutines-bom`, `kotlinx-coroutines-core`, `kotlinx-coroutines-core-jvm` (`1.9.0`)
  - `org.jetbrains.kotlinx:kotlinx-serialization-bom`, `kotlinx-serialization-core`, `kotlinx-serialization-core-jvm` (`1.6.3`)
  - `org.jetbrains:annotations` (`23.0.0`)
- **Copyright**: Copyright (c) JetBrains s.r.o. and Kotlin Contributors
- **License**: **Apache License 2.0**

### 3. Dependency Injection (Hilt, Dagger & JSR-330 / Jakarta Inject)
- **Libraries**:
  - `com.google.dagger:dagger`, `dagger-lint-aar`, `hilt-android`, `hilt-core` (`2.52`) — Copyright (c) The Dagger Authors / Google LLC — **Apache License 2.0**
  - `javax.inject:javax.inject` (`1`) — Copyright (c) JSR-330 Expert Group — **Apache License 2.0**
  - `jakarta.inject:jakarta.inject-api` (`2.0.1`) — Copyright (c) Eclipse Foundation / Jakarta Dependency Injection Contributors — **Eclipse Public License 2.0 (EPL-2.0)** / **BSD 3-Clause** (`https://www.eclipse.org/legal/epl-2.0/`)

### 4. Shizuku Integration Libraries
- **Libraries**:
  - `dev.rikka.shizuku:aidl`, `api`, `provider`, `shared` (`13.1.5`)
- **Copyright**: Copyright (c) Rikka Apps / Shizuku Contributors
- **License**: **Apache License 2.0** (`https://github.com/RikkaApps/Shizuku-API`)

### 5. Utility & Supporting Libraries
- **Okio**: `com.squareup.okio:okio`, `okio-jvm` (`3.4.0`) — Copyright (c) Square, Inc. — **Apache License 2.0**
- **Guava ListenableFuture**: `com.google.guava:listenablefuture` (`1.0`) — Copyright (c) Google LLC — **Apache License 2.0**
- **FindBugs JSR-305**: `com.google.code.findbugs:jsr305` (`3.0.2`) — **Apache License 2.0** / **BSD 3-Clause**

### 6. Build-Time & Test-Only Dependencies (Not Shipped in Release APK)
- **Android Gradle Plugin (`com.android.application:8.9.1`)**, **KSP (`2.0.21-1.0.28`)**, **Gradle Wrapper (`9.7.1`)** — **Apache License 2.0**
- **JUnit 4 (`junit:junit:4.13.2`)** — Copyright (c) JUnit Contributors — **Eclipse Public License 1.0 (EPL-1.0)**
- **AndroidX Test / Espresso (`androidx.test.ext:junit:1.2.1`, `androidx.test.espresso:espresso-core:3.6.1`, `androidx.room:room-testing:2.6.1`, `kotlinx-coroutines-test:1.9.0`)** — **Apache License 2.0**

---

## Charts, Fonts & Visual Assets
- **Telemetry Charts**: Implemented directly in Compose `Canvas` (`TelemetryCharts.kt`); zero external charting libraries are bundled.
- **Typography**: Uses Android platform system fonts (`FontFamily.SansSerif`, `FontFamily.Monospace`); zero third-party font files are bundled in `res/`.
- **Material Icons**: Vector icons from `androidx.compose.material:material-icons-extended` (`1.7.5`) — **Apache License 2.0**.

---

## License Texts Summary
- **Apache License 2.0**: Full text available at `https://www.apache.org/licenses/LICENSE-2.0`. Under Section 4, redistribution preserves upstream copyright/license notices and notes any modifications.
- **EPL-2.0 (`jakarta.inject-api:2.0.1`)**: Full text available at `https://www.eclipse.org/legal/epl-2.0/` (used unmodified as an API library dependency).
- **EPL-1.0 (`junit:4.13.2`)**: Used strictly for unit test execution, not packaged into release builds (`https://www.eclipse.org/legal/epl-v10.html`).
