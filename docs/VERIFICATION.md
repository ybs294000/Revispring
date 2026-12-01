# Verification

Verification is tied to source versions, artifact hashes and actual result files. A passing checkpoint does not establish acceptance of later bytes. Current release status is [RELEASE_1_4.md](RELEASE_1_4.md); device-only acceptance uses [PHONE_TEST_1_4.md](PHONE_TEST_1_4.md).

## Verification layers

| Layer | Coverage | Evidence |
| --- | --- | --- |
| JVM engine | Grading/version rules, timers, recall, analytics, planning, validation, recovery and portable data | `engine/build/test-results/test` |
| Android instrumentation | Room migrations/transactions, files/media, permissions, editors, lifecycle and critical UI | Per-device JUnit XML under ignored `artifacts/verification` |
| Signed/minified APK | Actual file pickers, imports/exports, study flows, process interruption, notifications and native compression | Exact-artifact receipts and runtime logs |
| Independent interoperability | Official Anki-generated fixtures and reimport of Android-produced packages | `release-1_4-native-anki` and final minified export receipts |
| Visual | Authentic rendered screens, enlarged text, themes and system-bar contrast | Reviewed captures with API/theme/artifact context |
| Phone acceptance | Audibility, headset routes, OEM timing, TalkBack and personal files | Owner device checklist; not established by emulators |

## Current 1.4 evidence

- **382 engine cases pass**, zero failures/errors/skips. The app JVM task has no test sources and is not counted as extra passing tests.
- The pre-contrast-fix full API26 suite passes **353 cases**. API37's corresponding full run passes352 and fails1 matching-authoring interaction; explicit keyboard dismissal repairs that targeted case. A subsequent full API37 run stopped before producing a complete report and is not counted as passing.
- Exact protected1.3 installations update to the pre-contrast-fix1.4 APK in place on API26/API37. SAF JSON before/after comparisons preserve all legacy values and preferences, allowing additive default fields. Evidence: `release-1_4-upgrade`.
- Independent official Anki26.09.4 reimports actual Android legacy/current/progress exports on both APIs:8original GUID notes,13cards, exact fields/maths,2checksum-exact images and explicit pause/progress behavior. Evidence: `release-1_4-native-anki`.
- The signed pre-fix APK passes physical answer recovery, all three sample objective kinds at3/3 and flashcard authoring/rating after restart. Background playlist playback, system Pause and microphone-service recording stages pass. The exact PDF annotation, page2 and bookmark survive two actual process restarts. Evidence: `release-1_4-runtime`, `release-1_4-media` and dedicated logs.
- Android8 navigation contrast is corrected: MainActivity and image inspection use WindowCompat edge-to-edge configuration with theme-controlled icons. The new actual-pixel dark/light/dark test passes on API26, as do all six assessment-authoring cases and the image-study flow. The final signed APK is built; exact runtime acceptance is separate.
- On the recovered API37 emulator, all **12 audio, card-draft and PDF cases pass**, with zero failures/errors/skips. Evidence: `healthy-audio-card-pdf/native`; log `20261201-112301-774-healthy-audio-card-pdf-api37.log`. This is a targeted suite, not the full354-case regression.
- The subsequent complete API37 run executes **354 cases: 350 pass and4 fail**. Original XML/logs remain in `final-full-354/api37-first-complete`. Assessment scrolling selected a background list; PDF lookup raced asynchronous composition; shortcut injection raced native focus; widget status text appeared before PendingIntent bindings. Repairs preserve saved-data, visible-action and actual intent assertions. All **16 affected assessment/PDF/keyboard/widget cases pass** afterward (`final-four-ui-repairs/api37`; log `20261201-152100-896-final-four-ui-repairs-api37.log`). The full repaired regression is separate and remains under acceptance.
- The next complete run executes **354 cases: 353 pass and1 PDF scrolling case fails**, with no errors/skips (`final-full-354/api37-repaired`). Its selector held a recycled lazy-item node while the restored PDF viewport loaded. The helper now waits for the actual restored page, uses existing window-insets support to dismiss the keyboard, and reacquires visible controls after non-mutating scrolling; click/save actions are not retried. All **4 PDF cases pass** (`final-pdf-current-node/api37`; log `20261201-161744-248-final-pdf-page-ready-api37.log`). The final full regression remains separate.

The pre-fix signed APK is preserved in `artifacts/checkpoints/1.4.0-before-system-bars`:6,556,091bytes, SHA256 `7438b4a8b56f4af94230c4b3114e1e41dfef805a3ed09a23509143fea37b6a62`. It is not the final post-fix handoff artifact.

## Process recovery and optional AI

Actual process-stop checks cover note, Q&A, question and card journals, raw invalid forms, undo/redo, media ownership and committed-receipt replay. The release-safety debug checkpoint additionally passes8real stops across AI preview/request/result/saved on both APIs, with distinct PIDs, Keystore reopening, frozen-image retention and no automatic resend. Its transport is simulated, with no provider calls. Evidence: `release-ai-process/verification.json`; final debug-byte repetition is separate.

Real synthetic provider checks passed host note generation and Android quiz generation through the compiled Groq transport, Android TLS, Keystore reopen, reviewed selected-only context, validation, explicit save and Room acknowledgement. Evidence: `live-groq-typed/api26.json` and `live-groq-typed-api37/api37.json`. No credential or personal study content is retained in these fixtures. Evidence-collection errors in optional diagnostic steps are not described as passing diagnostics. Provider availability, future output quality and account limits are not guaranteed by those requests.

## Unaccepted runs and repairs

Original failure XML and logs are retained rather than overwritten. The first broad API26 run passed345/353; stale dialog/permission assertions, onboarding fixtures, lazy composition, test-clock/accessibility coordination and moving system-picker coordinates caused8failures. Subsequent targeted repairs retained data, pixel and visible-action assertions. Matching authoring required explicit keyboard dismissal. The physical focus probe stopped in a still-open Android dialog after a touch reached the keyboard; its helper now waits for stable Start bounds. Media probes were corrected for actual subject-picker controls and the default expanded annotation section.

These failed/interrupted runs are not added to passing totals. Relevant evidence directories include `release-1_4-full-regression`, `release-1_4-clean-full`, `release-1_4-assessment-sync`, `release-1_4-matching-keyboard` and the named runtime logs.

A later API37 full run was contaminated by a pre-existing Android System UI ANR dialog. The screenshot and interrupted225-case report are retained under `final-full-354`; this run is unaccepted. After OS recovery, the connected-test preflight rejects blocking Android error dialogs before launching instrumentation. It does not suppress errors or dismiss them during tests.

The parallel packaging attempt encountered an internal Kotlin FIR lint-analysis failure. The isolated serialized engine/lint/debug/release/bundle run passes, including all382 engine cases. Its log is `20261201-104955-190-final-isolated-serialized-package.log`. Gradle defaults now serialize workers to match that successful invocation.

## Preserved public baselines

| Build | JVM cases | Android cases per API26/API37 | Artifact reference |
| --- | --- | --- | --- |
| 1.3 | 180 | 145 | [Release1.3](RELEASE_1_3.md) |
| 1.2 | 62 | 69 | [Release channels](GITHUB_BETA_RELEASE.md) |

Historical evidence does not establish new1.4 behavior. Published1.2/1.3 files and receipts remain unchanged.

## Reproducibility

Use the pinned wrapper/toolchain. `scripts/run_checks.ps1` writes a dedicated Gradle log; `scripts/verify_test_results.py` rejects empty, failing, skipped or insufficient suites. Instrumentation fixtures run only on verified disposable emulators. UI operations on one device and Gradle jobs are serialized. Generated evidence, logs, local configuration and credentials remain outside version control.
