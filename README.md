# Revispring

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/UI-Jetpack_Compose-4285F4)
![Offline first](https://img.shields.io/badge/Study-offline_first-246B55)
[![MIT License](https://img.shields.io/badge/License-MIT-blue)](LICENSE)

An offline Android study workspace for **quizzes, flashcards, notes and planned recall**. Keep study material on your device, focus on the content, and carry it between tools with portable exports.

No required account, advertisements or analytics SDK. Optional AI uses your own provider key and sends only the context you explicitly review and select.

## Study tools

- **Organize:** subjects and chapters, tags, search, backlinks, relationships, favourites, pins and recently opened material.
- **Practice:** eight quiz question types, passages/cases, marking overrides, hints, timers, shuffling, feedback, resumable attempts, historical review and retry incorrect answers.
- **Remember:** basic/reversed/cloze/typed/template/image-occlusion flashcards, audio cues, configurable recall schedules and workload limits.
- **Read and write:** Markdown, offline mathematics/chemistry, private images, Q&A, revision sheets, focus reading and durable editor undo/redo.
- **Listen:** recorded/imported audio notes, bookmarks, chapter playlists, speed/seek/repeat/resume and background media controls.
- **Work with documents:** PDF reading, page bookmarks, sidecar annotations, supported passages/regions to study content and printable exports.
- **Plan:** exams, syllabus, milestones, bounded study-plan suggestions, focus sessions, reflections, calendar, goals and local learning insights.
- **Keep control:** optional reminders and timer alerts, private-default widgets, shortcuts, light/dark/AMOLED, Sky/Forest and adjustable reading typography.
- **Protect your work:** Trash/recovery, independent copies, stale-write protection, manual/automatic verified backups and versioned JSON/CSV/media bundles.

Common Markdown/image exports and legacy/current Anki packages are supported with validation and compatibility warnings. Arbitrary scripts/add-ons, full Notion databases, Obsidian plugins, unlimited archives, OCR and transcription are outside the current implementation.

![Verified cases](https://img.shields.io/badge/Checks-382_JVM_%2B_354_cases_per_API-246B55)

## Screenshots

<p>
  <img src="docs/screenshots/1.4/quiz-light.png" width="240" alt="Quiz question with readable answer choices and compact navigation" />
  <img src="docs/screenshots/1.4/exam-plan-light.png" width="240" alt="Exam planning dialog showing a reviewed two-task study proposal" />
  <img src="docs/screenshots/1.4/notes-dark-large-text.png" width="240" alt="Dark distraction-free note reading at enlarged system text size" />
</p>

Authentic, visually reviewed captures from the signed 1.4.0 APK. [Capture context and review notes](docs/screenshots/1.4/README.md).

## Install and test

[**Download Revispring 1.4.0 APK**](https://github.com/ybs294000/Revispring-beta/releases/download/v1.4.0/Revispring-1.4.0.apk) · [Release and checksum](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.4.0) · [Verification report](docs/RELEASE_1_4.md) · [Phone checklist](docs/PHONE_TEST_1_4.md).

Automated/native and exact-artifact functional acceptance covers Android API 26 and 37. The sideload package requires Android 8.0 or newer; physical-device acceptance remains separate.

The preserved [public 1.3 beta](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.3.0-beta.1) is a separate older build and does not include the 1.4 feature expansion.

Before updating or uninstalling, export a full-library **media ZIP bundle** outside the app. JSON alone does not include image/audio/PDF bytes. Sideload packages use a development signing identity; a differently signed installation may require explicit export/import.

## Build

Use JDK 21, the Android SDK and the checked-in Gradle Wrapper. Configure the SDK with `ANDROID_HOME` or an ignored `local.properties`; no global Gradle installation is required.

```powershell
.\gradlew.bat :engine:test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

Instrumented fixtures modify debug-app data: run them on disposable emulators. The debug application ID is `com.studyapp.android.debug`; the release ID is `com.studyapp.android`.

Package a signed, minified sideload candidate with the existing local development-signing setup:

```powershell
.\scripts\package_candidate.ps1 -PublicFree -AllowOptionalAi
```

Credentials and signing material belong outside version control. See [toolchain](docs/TOOLCHAIN.md), [contributing](CONTRIBUTING.md) and [verification](docs/VERIFICATION.md) for reproducible checks and their limits. Local evidence is distinct from a remote CI run.

## Architecture and documentation

Kotlin, Compose Material 3, Room, Hilt, Coroutines/Flow, Navigation, Serialization, DataStore and Media3 form the native app. The JVM-only `engine` module owns grading, scheduling, planning, analytics and portable-data rules independently of Android UI.

[Documentation index](docs/README.md) · [Product specification](docs/PRODUCT_SPEC.md) · [Architecture and decisions](docs/ARCHITECTURE.md) · [Feature matrix](docs/ACCEPTANCE_1_4.md) · [Data formats](docs/JSON_FORMAT_SPEC.md) · [Markdown import](docs/MARKDOWN_IMPORT.md) · [Anki compatibility](docs/ANKI_COMPATIBILITY.md) · [Audio study](docs/AUDIO_STUDY.md) · [PDF workspace](docs/DOCUMENT_WORKSPACE.md) · [Privacy](docs/PRIVACY.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md)

## License

Project code is available under the [MIT License](LICENSE). Third-party components retain their own [licenses and notices](THIRD_PARTY_NOTICES.md). Imported study material remains subject to its original ownership and permissions.
