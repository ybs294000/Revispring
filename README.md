# StudyApp

Offline-first native Android quiz and revision app. Kotlin, Compose Material 3, Room, Hilt, Flow, Navigation Compose and DataStore. Android 8.0+ (API 26).

## Development

Install a compatible Android Studio, JDK 21 and Android SDK platform 37. Set ANDROID_HOME or create an ignored local.properties with sdk.dir. Use the checked-in Gradle Wrapper; no global Gradle required.

```powershell
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```

The app requests notification permission only when reminders are enabled. All study data stays local. Export a JSON backup regularly. No network permission or account. Publication, signing and Play Console configuration are separate release steps.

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
python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 16 --min-engine-tests 27
```

These counts describe the current release verification suite; update the expected counts when intentionally changing that suite.
