# Development and contributions

This is the private native Android source repository for Revispring. The public Revispring-beta repository distributes verified APKs and testing information. Contributions are covered by the root MIT license; third-party material must retain its original notices.

Use the pinned Gradle Wrapper, JDK21 and a compatible Android SDK. Read AGENTS.md and the active phase document before changing behavior. Keep grading/planning/scheduling in the independent engine module; Android adapters own storage, media, files and UI. Preserve migrations, historical snapshots and old portable formats. Do not commit credentials, keys, local SDK paths, logs or generated builds.

Run scripts/run_checks.ps1 with the relevant Gradle tasks; it stores logs in logs/phase-six. Retain XML and exact artifact receipts under ignored artifacts/verification. Do not edit app/engine sources while a Gradle build/test/lint is active. Use disposable emulators for instrumented fixtures; never clear a user's release app data.

Implement and test complete user-visible flows, including validation, cancellation, restart, accessibility, import/export and failure handling. Use focused visual checks where useful. Changes to native dependencies/shrinking require exact minified APK smoke tests. Update CHANGELOG, architecture decisions and verification evidence. Never claim live API/payment/microphone/physical-phone verification from mocks.

Do not replace published release assets. Keep a known-good installable checkpoint while developing. See docs/RELEASE_1_3.md for the protected baseline and docs/PHASE_SIX.md for current scope.
