# Repository guide

Revispring is an offline-first native Android study workspace. Use Kotlin, Jetpack Compose and Material 3. The display name is Revispring; retain `com.studyapp.android` and the StudyApp interchange identifiers for installation and backup compatibility.

## Architecture

- Keep grading, scheduling, planning, analytics, validation and version rules in the JVM-only `engine` module. Android adapters own Room, DataStore, files, Keystore, alarms, workers, media, widgets and navigation.
- Organize app code by feature with UI, repository/data and shared core boundaries. Use ViewModels, Coroutines and Flow.
- Preserve stable identifiers, immutable historical attempt snapshots, explicit Room migrations and older supported import formats. Never use destructive migrations as the production strategy.
- Treat imported content as untrusted. Validate bounds, references, archive paths and types before transactional publication. Imported HTML/scripts must not execute or gain arbitrary file/network access.
- Keep private media referenced by history, Trash, active drafts and generated work. Original Anki archives remain immutable; editable overlays must preserve source provenance.
- Ordinary studying requires no account or network. Do not add a backend, authentication, advertising, tracking or a developer-funded API service.
- Optional Groq BYOK requests require an eligible personal account/key, selected-context preview and explicit send. Protect keys with Keystore, exclude them from backups/logs and never send the library automatically. Do not infer provider memory or silently retry/fall back.

## Product and accessibility

The implemented 1.4 scope is catalogued in `docs/ACCEPTANCE_1_4.md`: subjects/chapters; quizzes and advanced assessments; flashcards; rich notes/Q&A/sheets; recall/reminders; exams/planning/analytics; audio/playlists; PDFs/printing; connected content; recovery; appearance; widgets and optional AI.

Prioritize study content. Root screens use compact bottom navigation without a repeated app-name header. Support system font scaling, clear labels, readable contrast, light/dark/system appearance and Sky/Forest palettes. Explain permissions through Settings and request them only for explicit actions. Denial must not block unrelated offline study.

## Verification

- Use the pinned Gradle Wrapper and JDK/SDK described in `docs/TOOLCHAIN.md`; do not hardcode machine-specific paths.
- Run engine tests for algorithm/model changes and appropriate Android, lint and assembly checks for integration changes. Test validation, cancellation, restart, accessibility and error handling as part of complete flows.
- Do not edit app/engine/test sources during an active Gradle run. Serialize Gradle jobs and UI operations on each emulator. Use only explicitly verified disposable emulators for destructive test fixtures; never clear a person's release-app data.
- Keep logs and generated evidence in ignored `logs/` and `artifacts/`. Record exact APK hashes, actual JUnit results and the limits of each check in `docs/VERIFICATION.md`.
- Minified-release acceptance must exercise modern compressed Anki import/export on the exact signed APK with independent Anki verification. Retain the zstd JNI/R8 boundary rules.
- Use a small number of visually inspected, authentic screenshots. Do not substitute screenshots for logical tests or claim physical-phone, live-provider or live-service results from mocks.

## Repository hygiene

Never commit credentials, signing keys, personal study exports, local SDK configuration or generated builds. Preserve published 1.2/1.3 artifacts and receipts. Keep an installable checkpoint while developing; do not replace published assets or publish unverified builds.

Documentation describes the product, architecture, usage and verification. Keep it current, remove conversational planning/history and exclude business or pricing plans. Retain applicable licenses and third-party notices. Update the changelog and architectural decisions for significant behavior changes.
