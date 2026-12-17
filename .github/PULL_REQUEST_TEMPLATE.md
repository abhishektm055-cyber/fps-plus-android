## Summary

<!-- Describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix
- [ ] Performance / resource efficiency improvement
- [ ] Documentation / CI / Maintenance
- [ ] Enhancement (preserves honest copy & reversibility)

## Verification Checklist

- [ ] `./gradlew testDebugUnitTest` passed
- [ ] `./gradlew assembleDebug` passed
- [ ] `./gradlew compileReleaseKotlin` passed
- [ ] `./gradlew assembleRelease` passed (Android Lint + R8 enabled)
- [ ] No fake performance claims, unverified assets, signing secrets, or raw personal device dumps added
- [ ] Any modified system setting uses `ReversibleStateRepository` snapshot/restore safely

## Device / Emulator Notes (If Applicable)

<!-- Device model, Android API level, RAM capacity, Shizuku status -->
