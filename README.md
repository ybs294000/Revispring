# Revispring

Offline-first native Android study app with quizzes, flashcards, notes, Q&A recall, revision sheets, focus sessions and daily planning. Kotlin, Compose Material 3, Room, Hilt, Flow, Navigation Compose and DataStore. Android 8.0+ (API 26).

## Try the current candidate

[Public early-beta download and screenshots](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.2.0-beta.1). This is a direct APK prerelease, separate from Google Play testing.

Install [Revispring-LATEST-test.apk](artifacts/Revispring-LATEST-test.apk) on an Android 8.0+ phone. See [phone testing instructions](TRY_THE_APP.md) and [delivery evidence](docs/PHASE_THREE_DELIVERY.md). This APK uses a development signature; no Play publication is claimed.

Rebuild and package on Windows with `./scripts/package_test.ps1` (uses the local Android development key; production keys are never used). Use `-SkipBuild` only after the checks have already passed for the current sources.

## Rich-content development checkpoint

The public 1.2 assets remain frozen while the expanded release is in progress. Current source adds offline mathematical rendering, full-library and selected-content ZIP bundles with verified raster images including optional historical snapshots, and common Obsidian/Notion-style Markdown/image ZIP imports with local note links and warning/mapping previews. See [bundle format](docs/NATIVE_BUNDLE_FORMAT.md), [remaining requirements](docs/PHASE_FIVE.md) and [actual test evidence](docs/VERIFICATION.md). Image attachment controls and native inspection/zoom are implemented in the development source. Bounded plain SVG drawings are supported too (docs/SVG_SUPPORT.md). Anki import/export is implemented for common legacy/current packages with shared provenance, explicit progress choices and independent Anki checks; see docs/ANKI_COMPATIBILITY.md for the exact verification status and limits. Scoped recall controls, inheritance, fixed/weekday/adaptive recurrence and independently timed durable reminder digests are implemented and passed the full 173-engine/129-tests-per-device regression. Maintenance/performance acceptance and Pro/automatic-backup app integration remain unfinished. Save development APKs under `artifacts/checkpoints`; do not run the default public packaging command against this unversioned work and overwrite the preserved 1.2 artifacts.

## Development

Install a compatible Android Studio, JDK 21 and Android SDK platform 37. Set ANDROID_HOME or create an ignored local.properties with sdk.dir. Use the checked-in Gradle Wrapper; no global Gradle required.

```powershell
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

The app requests notification permission when study reminders or timer-completion alerts are enabled. All study data stays local. Export a JSON backup regularly. No network permission or account. Publication, signing and Play Console configuration are separate release steps.

See docs/PRODUCT_SPEC.md, docs/ARCHITECTURE.md, docs/ROADMAP.md and docs/VERIFICATION.md. The application identifier is provisional and must be finalized before publication.

## Test builds and device verification

Developer builds use `com.studyapp.android.debug`; release builds use `com.studyapp.android`. This keeps developer/test data separate from the release installation. Run instrumented tests only on disposable emulators: their fixtures clear the developer app's study tables.

Physical-tap smoke test after installing an APK:

```powershell
python scripts/adb_smoke.py --serial emulator-5554 --app-id com.studyapp.android.debug
```

Use `--app-id com.studyapp.android` for the release candidate. Set ANDROID_HOME or pass `--adb`. The script is restricted to emulators, creates sample content and verifies selection persistence after force-stop/clear-task restart plus a complete three-type quiz. It does not clear or uninstall study data.

Installable candidate artifacts are in the ignored `artifacts/` directory. The test APK uses the local Android debug key, while the AAB is unsigned. Final publication requires a unique application ID, user-controlled upload signing, branding and Play Console review.

Check actual per-device execution after the test run (the runner can sometimes log an installation failure without failing the Gradle command):

```powershell
python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 99 --min-engine-tests 125
```

These minimum counts describe the current development regression suite, not the frozen public 1.2 APK; update them when intentionally changing the suite.

## Study workspace

Organize content within subjects and optional chapters. Use Review for the shared due queue, Today for focus timers and plans, and History for immutable quiz/review snapshots and completed sessions. Each content type has an independent revision toggle. Free practice records a review without moving its due date or consuming the daily scheduled-review limit.

Notes support a safe native Markdown subset, including headings, emphasis, lists, quotations and fenced code. Revision sheets are editable snapshots generated from explicitly selected local content. Q&A keywords provide transparent recall guidance; you self-rate the answer.

Full JSON format v3 contains study content, progress, sessions, reflections, plans and optional preferences; v1/v2 StudyApp backups remain importable. Deck CSV and note Markdown are also supported. StudyDesk JSON uses a different schema and is not directly compatible. See [portability](docs/JSON_FORMAT_SPEC.md) and [phase two](docs/PHASE_TWO.md).

Timer-completion notifications are optional and separate from daily reminders. They cover timed focus sessions and breaks, respect quiet hours and Android permissions, and offer precise-alarm access on newer Android versions. Delivery can be delayed when precise access is unavailable or Android restricts execution. See [timer behavior and verification](docs/TIMER_NOTIFICATIONS.md).
