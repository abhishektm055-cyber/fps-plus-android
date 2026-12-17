# Contributing to FPS +

Thank you for helping improve **FPS +**! Every contribution must preserve the project's core principles: **honest measurements only (no fake boost claims)**, **strict reversibility of system settings**, **lightweight resource usage**, and **respect for Android permissions & Google Play policies**.

---

## Development Setup

1. Install **JDK 17** (`JAVA_HOME`) and **Android SDK Platform 36** (`ANDROID_HOME`).
2. Clone your fork and open the project root in **Android Studio** (set Gradle JDK to `17`).
3. Verify local tests and builds before making edits:
   ```bash
   ./gradlew testDebugUnitTest compileReleaseKotlin assembleDebug
   ```

---

## Branch & Commit Conventions

- Keep `master` deployable; create topic branches for changes (for example `fix/...`, `feat/...`, `docs/...`, `perf/...`).
- Use clear, scoped commit messages (for example: `fix(overlay): debounce thermal status reads`, `docs(readme): clarify Shizuku reboot step`).
- Never commit `local.properties`, `keystore.properties`, signing keys, `.apk`/`.aab` files, R8 mapping files, or raw private `adb`/device dumps.

---

## Coding Standards

- Follow Kotlin official coding style (`kotlin.code.style=official`) and keep Compose state hoisted cleanly in `ViewModel` / `StateFlow`.
- Put platform Android framework/shell calls behind domain interfaces so core logic stays unit-testable on the JVM.
- Keep user-facing copy honest (`StringsHonestyAndIntentTest` verifies no deceptive boost/overclock claims appear in `strings.xml`).
- Preserve existing Room migrations (`MIGRATION_1_2`) and export updated Room schemas if modifying entities.
- Any modification affecting brightness, DND, animation scales, or display resolution/density must persist a reversible snapshot beforehand and restore safely on error or cancellation.

---

## Required Checks Before Opening a Pull Request

Run locally and confirm all pass:

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew compileReleaseKotlin
./gradlew assembleRelease
```

If you modify Room DAOs, overlay lifecycle, or UI navigation, also run `./gradlew connectedDebugAndroidTest` on an Android device or emulator and note your hardware/API level in the PR description.
