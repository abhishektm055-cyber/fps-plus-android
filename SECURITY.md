# Security Policy

## Supported Versions

| Version | Supported |
| --- | --- |
| `1.0.x` | Yes |

## Reporting a Vulnerability

**Please do not disclose security vulnerabilities, shell-injection bypasses, binder/permission flaws, or exploitable crashes in public GitHub issues or pull requests.**

To report a security issue privately:

1. Open the repository's **Security** tab on GitHub and click **Report a vulnerability** (**GitHub Private Vulnerability Reporting**).
2. Include as much detail as possible:
   - Affected component (for example `ShellExecutor`, `PackageNameSanitizer`, `PerformanceOverlayService`, `ShizukuShellUserService`, `FileProvider`, or `ReversibleStateStorage`).
   - Android version / device environment and reproduction steps.
   - Potential security impact (arbitrary command execution, unintended state persistence, unauthorized file exposure, or denial of service).
3. If Private Vulnerability Reporting is temporarily unavailable on the repository, open a minimal issue asking a maintainer to enable Private Vulnerability Reporting *without* posting exploit details publicly.

Maintainers aim to acknowledge private reports promptly, validate fixes with unit/instrumented regression tests, and coordinate disclosure once a patched release is ready.
