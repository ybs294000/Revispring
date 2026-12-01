# StudyApp 1.0 candidate delivery

> Historical version1.0 artifact report. Feature limitations below describe that version only. Current product scope and release acceptance are in [PRODUCT_SPEC.md](PRODUCT_SPEC.md) and [RELEASE_1_4.md](RELEASE_1_4.md).

This is the original 1.0 delivery record. See [second-phase delivery](PHASE_TWO_DELIVERY.md) for the verified 1.1 study workspace.

Native Kotlin/Compose app. The original1.0 scope includes subjects/chapters, comprehensive objective quizzes, persistent attempts/review/retries, revision scheduling, reminders, settings and portable data. Flashcards, notes and Q&A remain deferred.

## Artifacts

| File (relative to project) | Purpose | Bytes | SHA-256 |
|---|---|---:|---|
| artifacts/StudyApp-1.0.0-test.apk | Installable minified release code, signed with the local Android debug key for testing | 1834042 | `263f4eb9bf0d292ea59ffb339dca7a2e401e723e68f86fcd8386d77ee5f0beb5` |
| artifacts/StudyApp-1.0.0-unsigned.aab | Unsigned release AAB; production upload signing still required | 4617999 | `598e1f34e0131817760c81a5e05e0f61416a2e5c8c3ffec0b4a855a62ab87551` |

Keys are outside the repository. Artifact binaries, raw logs, local SDK paths and build caches are ignored. Debug application ID is `com.studyapp.android.debug`; release ID `com.studyapp.android` is provisional. Namespace remains `com.studyapp.android`.

## Commands and results

Executed environment checks included Java/Git version commands, Studio product metadata, SDK inventory, ADB device listing, AVD listing and emulator acceleration checks. JDK21 and Git were already usable. Installed SDK platforms 37.0/37.2, Build Tools36.0.0 and an API26 image; configured user SDK discovery. The API35 image already existed. Booted API26/API35 headless emulators for tests.

The following are the significant commands, with SDK paths expressed portably:

```powershell
git clone --depth 1 https://github.com/ybs294000/StudyDesk.git ../StudyDesk-reference
git init -b main
& "$env:ANDROID_HOME/cmdline-tools/latest/bin/android.exe" --no-metrics sdk install 'platforms/android-37.2' 'build-tools/36.0.0' 'system-images/android-26/google_apis/x86_64'
.\gradlew.bat wrapper --gradle-version 9.9.2 --distribution-type bin --gradle-distribution-sha256-sum 971fcd7150ca4ba04852c0b2ca0d2d0ab9468e14b03473eab19528809914c76b
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:bundleRelease :app:assembleRelease
.\gradlew.bat :engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleRelease :app:bundleRelease
python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 16 --min-engine-tests 27
python scripts/adb_smoke.py --serial emulator-5554 --app-id com.studyapp.android
python scripts/adb_smoke.py --serial emulator-5556 --app-id com.studyapp.android
```

Wrapper distribution checksums were verified. The wrapper was regenerated using Gradle9.9.2 and `--version` confirmed execution under JDK21. The test APK was signed locally with the existing Android debug key, checked with `apksigner verify`, and the AAB was checked with `jarsigner -verify` (unsigned as intended). No key material or signing configuration was committed.

Final automated results: **27 JVM tests, 16 instrumented tests on API26 and 16 on API35**, all passed with no skips. Lint: **0 errors, 1 expected warning** for predictive-back opt-in ignored on older Android. Debug/release assembly and unsigned AAB generation passed. The refreshed test APK also passed physical-coordinate/process-death smoke on both API26 and API35, scoring 3/3. Visual inspection included light mode and dark mode at 130% text. Details are in VERIFICATION.md.

## Decisions

Two modules separate a pure JVM engine from Android adapters/UI. Feature-oriented packages separate library, quiz, revision, history and settings. Integer milli-points and versioned frozen result snapshots make grading auditable. Room transactions protect imports/completion/revision writes; explicit migrations are required for future schemas. DataStore owns preferences. WorkManager delivers inexact local reminders with quiet hours, current preference checks and clock/timezone rescheduling. Storage Access Framework provides user-selected portability. No network permission or third-party tracking SDK.

## Remaining constraints

The silent Android Studio upgrade command was rejected by automatic execution review with “blocked by policy”; installed Studio2026.1.1 remains. CLI builds/tests work. Update the IDE to an AGP-compatible stable version for editing/sync. No production signing or Play upload was performed. Review the candidate on a physical phone and complete the remaining publication gates in RELEASE_CHECKLIST.md.

## Created files

72 source, configuration, schema, script and documentation files:

- `.editorconfig`
- `.gitattributes`
- `.gitignore`
- `AGENTS.md`
- `CHANGELOG.md`
- `README.md`
- `app/build.gradle.kts`
- `app/proguard-rules.pro`
- `app/schemas/com.studyapp.android.data.StudyDatabase/1.json`
- `app/src/androidTest/kotlin/com/studyapp/android/QuizFlowTest.kt`
- `app/src/androidTest/kotlin/com/studyapp/android/ReminderTest.kt`
- `app/src/androidTest/kotlin/com/studyapp/android/RepositoryTest.kt`
- `app/src/debug/kotlin/com/studyapp/android/TestDependencies.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/kotlin/com/studyapp/android/MainActivity.kt`
- `app/src/main/kotlin/com/studyapp/android/StudyApplication.kt`
- `app/src/main/kotlin/com/studyapp/android/core/AppModule.kt`
- `app/src/main/kotlin/com/studyapp/android/core/Reminders.kt`
- `app/src/main/kotlin/com/studyapp/android/core/StudyTheme.kt`
- `app/src/main/kotlin/com/studyapp/android/core/TimeChangeReceiver.kt`
- `app/src/main/kotlin/com/studyapp/android/core/ui/Components.kt`
- `app/src/main/kotlin/com/studyapp/android/data/SettingsRepository.kt`
- `app/src/main/kotlin/com/studyapp/android/data/StudyDatabase.kt`
- `app/src/main/kotlin/com/studyapp/android/data/StudyRepository.kt`
- `app/src/main/kotlin/com/studyapp/android/features/app/AppViewModel.kt`
- `app/src/main/kotlin/com/studyapp/android/features/app/ui/StudyApp.kt`
- `app/src/main/kotlin/com/studyapp/android/features/history/ui/HistoryScreen.kt`
- `app/src/main/kotlin/com/studyapp/android/features/library/ui/LibraryScreens.kt`
- `app/src/main/kotlin/com/studyapp/android/features/quiz/ui/QuestionEditorScreen.kt`
- `app/src/main/kotlin/com/studyapp/android/features/quiz/ui/QuizScreen.kt`
- `app/src/main/kotlin/com/studyapp/android/features/quiz/ui/StudyScreens.kt`
- `app/src/main/kotlin/com/studyapp/android/features/revision/ui/RevisionScreen.kt`
- `app/src/main/kotlin/com/studyapp/android/features/settings/ui/SettingsScreen.kt`
- `app/src/main/res/drawable/ic_history.xml`
- `app/src/main/res/drawable/ic_launcher.xml`
- `app/src/main/res/drawable/ic_library.xml`
- `app/src/main/res/drawable/ic_notification.xml`
- `app/src/main/res/drawable/ic_revision.xml`
- `app/src/main/res/drawable/ic_settings.xml`
- `app/src/main/res/values/styles.xml`
- `app/src/main/res/xml/backup_rules.xml`
- `app/src/main/res/xml/data_extraction_rules.xml`
- `build.gradle.kts`
- `docs/ARCHITECTURE.md`
- `docs/DELIVERY.md`
- `docs/IMPORT_EXPORT.md`
- `docs/PRIVACY.md`
- `docs/PRODUCT_SPEC.md`
- `docs/REFERENCE_AUDIT.md`
- `docs/RELEASE_CHECKLIST.md`
- `docs/ROADMAP.md`
- `docs/TOOLCHAIN.md`
- `docs/VERIFICATION.md`
- `engine/build.gradle.kts`
- `engine/src/main/kotlin/com/studyapp/engine/Models.kt`
- `engine/src/main/kotlin/com/studyapp/engine/Portability.kt`
- `engine/src/main/kotlin/com/studyapp/engine/QuizEngine.kt`
- `engine/src/main/kotlin/com/studyapp/engine/ReminderPolicy.kt`
- `engine/src/main/kotlin/com/studyapp/engine/RevisionPlanner.kt`
- `engine/src/test/kotlin/com/studyapp/engine/EdgeCasesTest.kt`
- `engine/src/test/kotlin/com/studyapp/engine/EngineTest.kt`
- `engine/src/test/kotlin/com/studyapp/engine/RevisionPolicyTest.kt`
- `engine/src/test/kotlin/com/studyapp/engine/SnapshotTest.kt`
- `gradle.properties`
- `gradle/libs.versions.toml`
- `gradle/wrapper/gradle-wrapper.jar`
- `gradle/wrapper/gradle-wrapper.properties`
- `gradlew`
- `gradlew.bat`
- `scripts/adb_smoke.py`
- `scripts/verify_test_results.py`
- `settings.gradle.kts`
