# Revispring

An offline native Android study workspace for quizzes, flashcards, notes, Q&A, revision, focus sessions and daily planning. Android 8.0+ (API 26). Kotlin, Compose Material 3, Room, Hilt, Coroutines/Flow, Navigation, Serialization and DataStore; grading and scheduling live in the independent JVM engine.

## Try the 1.3 beta

[Public download](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.3.0-beta.1) · [Local APK](artifacts/candidates/1.3.0/Revispring-1.3.0-beta.apk) · [Phone testing](TRY_THE_APP.md) · [Release evidence](docs/RELEASE_1_3.md).

This is minified release code with a development signature. All conveniences are unlocked. No account, Internet/billing permission, ads, analytics, backend or AI service. Purchases cannot run in this beta. The preserved [public 1.2 fallback](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.2.0-beta.1) and its original files remain available; it does not include the new rich-content features.

Export a bundle with images before changing devices or uninstalling. JSON and standalone Markdown retain image references without image bytes. A future Play-signed installation may require export/re-import rather than an in-place update from this development-signed APK.

## Development branch

The private phase-six branch is developing 1.4. It adds exam planning, local learning insights, audio notes/playlists and audio cards, advanced assessments, native cloze/typed/reversed/occlusion cards, PDF reading/passage study, printable exports, unified content search/relationships, independent copies and guarded Trash recovery, durable note/Q&A authoring and optional Groq BYOK generation with a local study profile, with further accepted features and verification still in progress. The public downloads above remain the verified 1.3 baseline. See [Phase Six](docs/PHASE_SIX.md) [PDF workspace](docs/DOCUMENT_WORKSPACE.md), [printing](docs/PRINTING.md) and [audio study](docs/AUDIO_STUDY.md) for current evidence and limitations.

## Included

- Subjects and optional chapters/units; single/multiple-choice and true/false quizzes, marking/hint overrides, timers, shuffling, feedback, persistent attempts, historical review and retry.
- Flashcards, Markdown notes, Q&A recall, revision sheets, focus/break/stopwatch sessions, reflections and next-day plans.
- Scoped adaptive/fixed/weekday recall, inheritance, pause, quiet hours, snoozing, independent reminders and timer-completion notifications.
- Offline maths/chemistry, raster/plain SVG attachments and inspection, full/selected image bundles, common Obsidian/Notion Markdown ZIP imports, common legacy/current Anki packages and explicit scheduling choices.
- Named exam presets, stale-safe bulk collection tools, optional verified automatic backups, conservative history/draft-aware cleanup and 10,000-card decks/CSV within byte bounds.
- Sky white/light blue and Forest palettes, light/dark/system appearance, large-font navigation and optional permission explanations.

Import compatibility is bounded and warnings are shown. Arbitrary Anki scripts/add-ons/audio/video, full Notion databases/Obsidian plugins and unlimited archives are not supported. The public 1.3 APK does not include BYOK AI or audio playlists. Audio playlists are implemented on phase-six; BYOK is under verification on phase-six; live-provider acceptance is pending a user-owned key. See [BYOK boundaries and evidence](docs/BYOK_INTEGRATION.md).

## Build and verify

Use JDK 21 and the Android SDK specified in the pinned Gradle catalog. Set ANDROID_HOME or use an ignored local.properties; run the checked-in wrapper. No global Gradle installation is required.

```powershell
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease
.\gradlew.bat :app:connectedDebugAndroidTest
python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 145 --min-engine-tests 180
.\scripts\package_candidate.ps1 -SkipBuild
```

Phase-six packaging intentionally requires `-AllowOptionalAi` to accept its optional AI Internet permission. This does not alter the preserved 1.3 artifacts or their permission inventory.

Run instrumented tests on disposable emulators only: fixtures modify the debug app's study data. Debug package `com.studyapp.android.debug` is separate from release `com.studyapp.android`. The preserved 1.3 suite passed 180 JVM and 145 Android cases per API26/API37 emulator, no failures/errors/skips. Final exact-APK and visual evidence is in [RELEASE_1_3.md](docs/RELEASE_1_3.md).

The default source set excludes the Play SDK. A separately enabled paid adapter is prepared and compile-checked, with client-only verification limits and real license-test gates documented in [PLAY_BILLING.md](docs/PLAY_BILLING.md). Core learning, manual backup and saved-content access stay free.

## Documentation

[Architecture](docs/ARCHITECTURE.md), [product scope](docs/PRODUCT_SPEC.md), [roadmap](docs/ROADMAP.md), [verification](docs/VERIFICATION.md), [privacy draft](docs/PRIVACY.md), [format v5](docs/JSON_FORMAT_SPEC.md), [Anki compatibility](docs/ANKI_COMPATIBILITY.md), [Markdown import](docs/MARKDOWN_IMPORT.md), [storage limits/benchmarks](docs/STORAGE_MAINTENANCE.md) and [Play release gates](docs/RELEASE_CHECKLIST.md).

Play publication requires owner-controlled account verification, signing, listing/privacy materials, applicable testing and review. No Play upload or live sale is claimed.
