# Second-phase delivery — 2026-11-22

> Historical version1.1 artifact report. Feature limitations below describe that version only. Current product scope and release acceptance are in [PRODUCT_SPEC.md](PRODUCT_SPEC.md) and [RELEASE_1_4.md](RELEASE_1_4.md).

## Scope

Native study workspace added to the original quiz candidate: flashcards, Markdown notes, Q&A recall, revision sheets, unified revision/history, focus/break/stopwatch sessions, reflections, daily plans and plan-aware reminders. Feature toggles and v2 backups cover the new data. No backend, AI integration, advertising, analytics, authentication or paid service was added.

Application version 1.1.0, versionCode 2, minSdk26, targetSdk37. The original 1.0 artifacts remain available. The separate developer ID still ends in `.debug`.

## Local artifacts

| Artifact in ignored artifacts/ | Bytes | SHA-256 |
|---|---:|---|
| StudyApp-1.1.0-test.apk | 2276466 | `1fb37a032a5576ca726ac1c810c147efc4555cab4057b49b8ab22912f4b2bec5` |
| StudyApp-1.1.0-unsigned.aab | 5626629 | `d726b43f535b8775587a1cffc8cb1bd77617046b3cd0d74f7fc0b99fa68d9ec0` |

APK is minified release code signed locally for testing with the existing Android debug key outside Git. AAB remains unsigned; it is not ready for Play upload until user-owned signing and release identity are finalized. Signature and APK metadata were checked; no Internet permission or debug test provider is present. `artifacts/checksums-1.1.0.json` records the same hashes.

## Verification

47 JVM engine tests and 40 Android instrumented tests per emulator passed on Android 8/API26, Android 15/API35 and Android 17/API37 (120 Android executions), no failures/errors/skips. API37 uses 16 KiB pages. Results were checked independently of Gradle's exit code.

Debug assembly, minified release assembly, unsigned bundle generation, debug lint and release vital lint passed. Debug lint has 0 errors and one reviewed predictive-back attribute warning on older Android. The app-only JVM task has no tests; the independent engine and instrumented suites provide coverage.

Room migration tests preserve original payload bytes. Actual install upgrade 1.0→1.1 on API26 preserved an existing subject and completed 3/3 quiz result without clearing data. Full backup restore/conflict rollback, actual ContentResolver JSON/CSV/Markdown operations, notification posting/settings, shared revision quota and new Compose workflows are covered. See VERIFICATION.md for details.

Physical-coordinate minified release smoke passed on API26 and API37: selected quiz answer persisted across force-stop; all three question types scored 3/3; flashcard authoring/reveal/rating survived process death with the new due date; focus timer pause/process-death/resume/finish passed. API37 used dark mode at 130% system text. API26 initially hit a key as the dialog IME changed its layout; after the smoke script waited for/dismissed that keyboard, the complete rerun passed. App source and artifact hashes did not change. Temporary emulator font/night settings were restored and the owned emulators were stopped.

## Significant commands executed

```powershell
# Additional runtime coverage; SDK located through the environment
& "$env:ANDROID_HOME/cmdline-tools/latest/bin/android.exe" --no-metrics sdk install 'system-images/android-37.2/google_apis_ps16k/x86_64'
.\gradlew.bat :engine:test :app:assembleDebug
.\gradlew.bat :engine:test :app:connectedDebugAndroidTest
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease
python scripts/verify_test_results.py --expected-devices 3 --min-device-tests 40 --min-engine-tests 47
python scripts/adb_smoke.py --serial emulator-5558 --app-id com.studyapp.android --workspace
python scripts/adb_smoke.py --serial emulator-5556 --app-id com.studyapp.android --workspace
```

Headless emulators were used; ADB verified page size, installed the signed test APK with `install -r`, exercised physical taps/process death, and inspected before/after upgrade hierarchy and package metadata. Local apksigner verified the test APK, jarsigner confirmed the bundle unsigned, and aapt checked permissions/provider absence. No production keys were created or committed.

## Decisions and files

See ARCHITECTURE.md ADR010–013: typed content and additive schema migration; shared review allowance; interval-based timing/atomic reflection planning; safe native text and legacy reference boundaries. JSON_FORMAT_SPEC.md describes formats and limits. STUDYDESK_REFERENCE.md records the older Flutter project's relevance and incompatible formats. PHASE_TWO_FILES.md lists changed and created files.

## Remaining acceptance and publication work

Review on the user's physical phone, including visual/accessibility behavior, system document providers and OEM notification delays. Native Markdown is a subset (no LaTeX/wiki links/rich HTML); keyword guidance is self-assessed; the interval scheduler is transparent and is not FSRS. Focus timers reconstruct elapsed time after a restart but do not promise a background completion alarm. Full backups are bounded to 20 MiB. StudyDesk exports require an explicit future converter.

Finalize application name/ID, branding, user-owned upload signing, privacy/listing materials and applicable Play Console testing/review. Existing Studio2026.1.1 still needs an AGP-compatible IDE update; its earlier silent update was blocked by automatic execution policy. CLI build/test works. No upload or publication was performed.
