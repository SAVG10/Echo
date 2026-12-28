# Contributing to Echo

Thank you for contributing to **Echo**. Follow these guidelines to ensure an efficient development and review process.

## Proposing Contributions
- Substantial features, refactors, or UI redesigns should be discussed before implementation. Open an issue in this repository to outline your proposal.
- Straightforward bug fixes, documentation improvements, or minor corrections can be submitted directly as a Pull Request.

## Branch and Pull Request Workflow
When contributing:
- Fork the repository and create a descriptive branch (e.g., `fix/folder-reorder`, `docs/readme-update`).
- Keep pull requests focused on a single change or bug fix. Avoid mixing unrelated refactors, cosmetic tweaks, or mass reformatting with functional changes.
- Keep your branch reasonably synchronized with `main`.
- Provide a clear PR description explaining what was changed and why.
- Include relevant testing and validation details with your PR.

## Development Setup
- **JDK**: Java Development Kit 17 (or Android Studio's bundled JBR).
- **Android SDK**: `compileSdk = 36`, `targetSdk = 35`, `minSdk = 24`.
- **C/C++ NDK & CMake (optional)**: CMake `3.22.1` and Android NDK `27.0.12077973` (enabled automatically if installed locally).

## Build and Test Commands
Run Gradle commands from the repository root.

Build (Linux / macOS):
```bash
./gradlew assembleDebug
```

Build (Windows PowerShell):
```powershell
.\gradlew.bat assembleDebug
```

Unit tests (Linux / macOS):
```bash
./gradlew testDebugUnitTest
```

Unit tests (Windows PowerShell):
```powershell
.\gradlew.bat testDebugUnitTest
```

## Code Quality
- Follow idiomatic Kotlin and Jetpack Compose conventions.
- Keep **Echo** 100% offline — do not re-introduce `INTERNET`, telemetry, or remote tracking permissions.
- Write unit tests for new logic, fixes, and edge cases.
- Keep diffs focused and minimal. Avoid unnecessary third-party dependencies.

## Review Process
All pull requests require review and approval by the repository maintainer (**SAVG10**) before merging.

## Dependencies and Licensing
**Echo** is licensed under the **GNU General Public License v3.0 (GPLv3)** (see [LICENSE](LICENSE) and [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)).

All contributed code and dependencies must be strictly compatible with GPLv3.
