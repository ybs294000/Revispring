# Verification ledger

## Final verified candidate — 2026-11-21

- Engine: **27 JVM tests passed**, 0 failed/errors/skipped.
- API26 Android 8.0 emulator: **16 instrumented tests passed**, 0 failed/errors/skipped.
- API35 Android 15 emulator: **16 instrumented tests passed**, 0 failed/errors/skipped.
- `scripts/verify_test_results.py --expected-devices 2 --min-device-tests 16 --min-engine-tests 27`: passed, independently checking executed per-device counts.
- Debug and minified release APK assembly and unsigned AAB generation: passed.
- Debug lint and release vital lint: passed. One reviewed warning: predictive-back opt-in is ignored below API33; the API26 run confirms legacy back still works. No lint baseline or disabled checks.
- Application JVM test task has no separate app tests; logic is covered by :engine and Android integration tests.
- A prior 14-test suite passed on both devices before expanded retry coverage was added. The final 16-test suite includes retry UI, retry after source deletion and transactional daily-limit checks.
- Physical coordinate-tap smoke passed on API26 and API35, including selected-answer persistence after force-stop/clear-task restart and a complete three-type quiz scoring 3/3. Minified release code also passed on API35 in dark mode at 130% system text size.
- Final artifact checksums are stored in `artifacts/checksums.json`; see DELIVERY.md for packaging status.

The final isolated run is recorded in `isolated-verification.log`; JUnit XML is under `engine/build/test-results/test/` and `app/build/outputs/androidTest-results/connected/debug/`. Build outputs and raw logs are intentionally ignored by Git.

## Test coverage

Grading: exact/partial multiple-choice, single choice, true/false, skipped answers, overrides, negative totals, hint penalties, rounding, passing thresholds and invalid options. Attempts: total/question expiry, restoration, locked answers, shuffling, retries, immutable result/grade snapshots and unsupported/tampered imports. Revision: intervals, lapses, archived/missing content, local-day quota and due eligibility. Reminders: quiet hours, DST/timezone calculations, permission-denied policy, actual Android notification posting/suppression and settings round trip. Persistence: atomic imports, idempotent completion, backup restore, source deletion, file database reopen and snapshot-based retry. UI: authoring, multi-question completion, activity recreation and incorrect-answer retry.

## Practical verification limits

No physical OEM phone, API37 runtime, manual TalkBack session, multi-day battery-delayed reminder delivery or Play pre-launch report has been tested yet. File-format parsing and database import/export are tested; the system document-picker/provider matrix still needs user/device acceptance. There is no store publication or production signing claim.

## Development history

## Environment

Windows, JDK Temurin 21.0.11, Git 2.53.0, existing Android Studio 2026.1.1, API35 AVD studydesk_api35; WHPX usable. SDK discovery missing from PATH at initial inspection.

Silent Studio update was blocked by automatic execution policy. Existing IDE retained. Gradle/SDK setup and command-line verification continue independently.

## Runs so far (not final release sign-off)

| Run | Result |
|---|---|
| Wrapper generation, Gradle 9.6.0 + SHA-256 | Passed |
| First engine suite | 14 passed |
| First Android assembly | Failed: Compose needed compile API >=37.1; corrected to 37.2 |
| Repository compile | Fixed nullable cross-module smart casts |
| Debug assembly | Passed |
| Expanded engine suite | 22 passed, 0 failures |
| First emulator suite | All 8 repository tests passed; test-only Hilt entry point setup failed in 3 tests |
| Corrected emulator suite | 11/13 passed; two UI failures investigated |
| Authoring correction + stable navigation | 12/13 passed; multi-question test failed at submission in the suite |
| Isolated multi-question UI test via adb instrumentation | Passed, including activity recreation and submission |
| Fresh debug lint | Finished: 1 local.properties escape error and 3 warnings; fixes applied, rerun pending |
| Gradle 9.9.2 wrapper generation | Passed; full verification pending |

An earlier lint worker stopped making useful progress during source rewrites; stopped only the identified task's Gradle client/daemon and ran lint in a fresh process with stable source files. Fresh lint completed normally. No checks were disabled or baselined.

First visual inspection found mojibake from Windows cp1252 file rewrites. Repaired affected UI strings and added .editorconfig UTF-8 settings. Remaining source edits use explicit UTF-8. Only one screenshot was needed for this finding.

Current test devices: API35 studydesk_api35 and API26 studyapp_api26, both headless with WHPX. Device coverage/results will be recorded separately after execution.

## Final corrections

- Persisted calculated grade/result snapshots with a grading-version field and timeout completion coverage.
- Trimmed retry titles to the supported maximum and added long-title, source-deletion and end-to-end retry tests.
- A manually installed smoke APK caused the API26 runner to execute zero tests while Gradle still returned success. Added a separate `.debug` developer application ID and an explicit per-device report verifier. Final counts above were checked after that correction.
- Android notification posting assertions wait for the asynchronous system delivery result.
- Coordinate input after ActivityScenario recreation was unreliable in the Compose test harness. Accessibility actions verify those controls; separate ADB physical-tap/process-death smoke tests verify actual touch input.

Final refreshed test APK (SHA-256 `263f4eb9bf0d292ea59ffb339dca7a2e401e723e68f86fcd8386d77ee5f0beb5`) passed physical-coordinate/process-death smoke on **both API26 and API35** after the retry-title fix. Each run finished the three-type quiz with 3/3 points.
