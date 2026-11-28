# Verification ledger

## Phase five content/storage foundation — 2026-11-24 (work in progress)

- `:engine:test`: **93 tests**, zero failures/errors/skips, independently counted from XML. New tests cover safe rich-text/math parsing, local-media references and bounds, nested cloze/templates/unsupported behavior, bounded protobuf metadata and independently Anki-generated media indexes. The existing Pro policies remain included.
- `scripts/generate_anki_fixtures.py --write-test-resources`: official Anki 26.9.4 independently exported and reimported **four** legacy/current, scheduled/content-only packages. Every round trip retained **13 cards, eight notes and exact bytes of three media files**. Full packages and the isolated tooling remain ignored; small original metadata/native-decompression fixtures are tracked.
- `:engine:test :app:connectedDebugAndroidTest :app:assembleDebug`: **75 Android tests on each API26/API37 emulator**, zero failures/errors/skips (`phase5-foundation-regression-final.log`). Independently checked with `scripts/verify_test_results.py --expected-devices 2 --min-device-tests 75 --min-engine-tests 93`; saved full-run XML/logs in ignored `artifacts/verification/phase5-foundation-full` before the next targeted run.
- After bounding payload-hash/migration memory and tightening invalid cloze ordinals, fresh engine tests plus **seven storage/migration/native-format tests on each emulator** passed (`phase5-storage-streaming-tests.log`). That run included debug assembly; XML totals independently checked with minimum seven per device and 93 JVM tests. Migration tests use real multi-megabyte Unicode collections, reopen and Flow reads, identical-digest reuse after migration, corruption/missing chunks and rollback.
- Independent modern Anki compressed SQLite/media fixtures exercise the actual Android zstd AAR and platform SQLite. The first full run caught API26's optimizer selecting an index requiring Anki's absent `unicase` collation. The native read-only reader now uses explicit non-indexed scans and binary projections; the corrected full suite and targeted rerun pass. API37 uses 16 KB memory pages. All four native ABIs' ELF PT_LOAD alignments were separately inspected: 16384 bytes each.
- Debug lint, debug APK, minified release APK and unsigned AAB all passed (`phase5-foundation-release-final.log`). Fresh lint: **zero errors, one reviewed API33 predictive-back attribute warning**. The compression dependency uses the version catalog with an explicit AAR artifact; the newly introduced catalog warning was fixed. APK native libraries match the expected AAR bytes across all four ABIs, and the release APK passes SDK zipalign with 16 KB native alignment. No new public beta, final expanded APK acceptance or rich-content visual sign-off is claimed.

The existing `artifacts/Revispring-LATEST-test.apk` still hashes to `803a0869b78283ea8b8f87a8d49efcb1e34f39ed0e6efa0609ea5d6953b03c01`. The public 1.2 beta and its release assets are unchanged. Renderer/editor integration, media and bundle/APKG app workflows, larger-library performance/maintenance, Pro adapters and expanded visual/final-artifact checks remain required under PHASE_FIVE.md. These foundations do not count as completed user-facing rich-content features.


## Phase four foundation in progress — 2026-11-23

The first pure-JVM Pro policies are implemented: named exam-preset validation/stale-edit protection; purchased/pending/offline-query entitlement decisions; and retention planning that protects a newly verified backup even after clock rollback. Ten new tests cover bounds, duplicates, stale editors, immutable attempt configuration, pending/unverified purchases, revocation after a successful query, beta isolation and randomized retention partition invariants.

`:engine:test` freshly executed **72 tests**, zero failures/errors/skips (`phase4-engine-foundation.log`); XML totals were checked separately. These policies are not yet integrated into the app UI, provider/worker adapters or Play Billing. No new APK or new Android test run is claimed for this foundation step. The installable 1.2 candidate and its 62-test engine evidence below remain the existing packaged release baseline.

## Revispring 1.2 release candidate — 2026-11-23

- **62 JVM engine tests** and **69 Android tests per emulator on API26 and API37** passed, with zero failures/errors/skips: 138 Android executions. `scripts/verify_test_results.py --expected-devices 2 --min-device-tests 69 --min-engine-tests 62` independently confirmed executed reports.
- Final debug/minified release APK and unsigned AAB builds passed in `release-acceptance-final.log`. Fresh debug lint: **0 errors, 1 reviewed API33 predictive-back attribute warning**. Release vital lint passed. No baseline/suppression was added.
- Hardening covers snapshot consistency through edits/deletion, atomic ID validation, immutable attempts, stale/duplicate review actions, quota/switch handling, timestamps/counters, UTF-8 BOM and stale import previews, concurrent saves, unsaved drafts/reflections, 200% text, landscape and timer claims/cancellation/permissions/restore. Palette defaults preserve older backups; Sky/Forest round-trip through JSON/DataStore.
- External coordinate-driven minified emulator smoke covers three-type quiz scoring, selected-answer/flashcard persistence across process death, focus pause/resume/finish and actual Downloads-provider v3 JSON export/import. A real API26 1.1→1.2 update preserved prior study data. See PHASE_THREE_DELIVERY.md for artifact and stage evidence.
- API37 naturally delivered a one-minute completion after its background process was killed, and notification tapping opened the saved completed session. Real permission revocation consumed a due completion without posting or replay after permission regrant. A forced diagnostic WorkManager dispatch from an earlier experiment is **not** counted as a natural delivery pass; native alarms are now primary, with WorkManager recovery.
- Eight representative final-release captures were reviewed for Sky/light, Forest/dark, permissions and 200% root navigation. Visual inspection found cramped five-item labels at large text; a labelled bottom navigation menu fixes this without capping font scaling. Final captures verify the change. Automated landscape tests preserve reflection drafts and usable controls.
- An intermediate API26 note-flow test timed out looking for an uncomposed card. Note saves now clear editor focus; the test verifies persistence, then scrolls to the lazy row. The corrected full suite passes on both devices. Intermediate failures are retained in ignored logs and are not reported as passing runs.
- APK signature and manifest metadata were checked; no Internet permission or production key. AAB remains unsigned. Phone/TalkBack/OEM battery/provider acceptance and Play identity/signing/testing/listing gates remain. Current name research is preliminary, not trademark clearance.

The final-artifact background timer probe and captured file details are recorded in [delivery](PHASE_THREE_DELIVERY.md). [TRY_THE_APP.md](../TRY_THE_APP.md) is the phone handoff. Raw logs, captured test data, screenshots and binaries are ignored by Git.

## Second-phase 1.1 candidate — 2026-11-22

- **47 engine tests** passed; **40 Android tests per emulator** on API26/Android 8, API35/Android 15 and API37/Android 17. Zero failures, errors or skips; independently verified JUnit XML counts.
- API37 image uses 16 KiB pages (`getconf PAGE_SIZE` = 16384).
- New engine coverage: keyword normalization including Indic combining marks, card CSV quoting/Unicode, shared revision quota, per-kind switches, Markdown blocks/sheet truncation, elapsed intervals/deadlines, pause gaps, overlapping imported focus periods, midnight/DST totals and bounded plan suggestions.
- Room schema1→2 migration preserves original subject/chapter/quiz/attempt payload bytes and reopens under schema2. Repository tests cover atomic/idempotent ratings, source deletion/edit snapshots, shared quotas, schedule preservation on rename, empty note drafts, v2 restore/conflict rollback, concurrent plan changes and reflection-plus-task rollback/idempotency.
- Android ContentResolver tests use a debug-only FileProvider for full JSON export/restore, UTF-8 Markdown import/export and multiline CSV card import/export. Release manifest was inspected: this provider is absent. The external system picker and cloud storage provider matrix still need phone acceptance.
- Compose flows cover flashcard authoring/reveal/activity recreation/rating, Markdown note reading and generated sheet, Q&A authoring/keyword recall/historical answer preservation, focus pause/recreation/reflection/next-day completion, and per-content scheduling switches. Original quiz authoring/completion/retry tests still pass.
- Notification tests cover actual posting/suppression and an unfinished plan with revision disabled; the plan-reminder switch suppresses it. Expanded DataStore round-trip includes every new preference.
- Debug, minified release APK and unsigned AAB builds passed. Debug lint: **0 errors, 1 expected UnusedAttribute warning** for predictive back below API33. Release vital lint passed. App-only JVM task has no tests; engine and Android suites provide coverage.
- Actual installation upgrade on API26 from versionCode1/1.0.0 to versionCode2/1.1.0 passed without clearing data. Existing subject and saved 3/3 quiz result remained accessible. Before/after UI hierarchies are retained in ignored artifacts.
- Minified release physical-coordinate smoke passed on API26 and API37: quiz answer restoration/3-of-3 score, flashcard authoring/reveal/rating/future due after force-stop, and focus pause/process-death/resume/finish. API37 used dark mode and 130% text. API26 reran successfully after correcting the smoke script to settle/dismiss a moving dialog IME before tapping Start; no app change was needed. See PHASE_TWO_DELIVERY.md.

Significant logs: `phase2-final-validation.log`, `phase2-release-workspace-smoke.log`, `phase2-release-api26-smoke-rerun.log` (ignored). File reports remain under the standard Gradle outputs. No screenshot matching tests were introduced.

## Original 1.0 candidate — 2026-11-21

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

For the original candidate, API37 runtime and real document-provider I/O were pending. The second-phase results below extend that coverage. Physical OEM devices, manual TalkBack, multi-day battery-delayed delivery, system picker/provider variations and Play pre-launch reports still require acceptance. No production signing or publication is claimed.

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


## Rich maths checkpoint — 2026-11-25

Expanded source passed 96 JVM tests and 79 Android tests on each of API26 and API37, zero failures/errors/skips. Independent XML verification used `python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 79 --min-engine-tests 96`; evidence is under `artifacts/verification/phase5-maths-full`. Coverage includes offline KaTeX/mhchem/MathML, hostile HTML/resource blocking, physical formula-option taps, recreation, grading, deleted-source historical snapshots, editor previews and 200% landscape flashcards.

`:engine:test :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease --console=plain` passed in 3m21s (`phase5-maths-release-check.log`). Explicit emulator capture via `python -X utf8 scripts/capture_rich_math.py --serial emulator-5556` passed both UI tests and verified three fresh PNGs with APK/image hashes, under `artifacts/verification/rich-math-manual/20261125T072132290129-emulator-5556`. Sky quiz and large-text landscape card images were visually inspected; both aligned formula lines fit after fixing full-document measurement. Real TalkBack/OEM acceptance, image attachments and Anki/bundle app integration remain unproven.


## Image/archive boundary checkpoint — 2026-11-25

`:engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug` with the ImageStorageTest, RichWebViewTest and SafeZipAndroidTest class filter passed in 50s (`phase5-media-boundary-verified.log`). Independent report verification confirms **101 JVM tests and eight targeted Android tests on each API26/API37**, zero failures/errors/skips. XML/log/lint evidence is preserved under `artifacts/verification/phase5-media-boundary`. Lint has zero errors and the same two reviewed warnings (API33 predictive-back attribute; programmatically constructed WebView not intended for XML inflation).

Tests cover byte-identity deduplication/export, spoofed/broken/oversized input, cancelled staging and caller stream ownership, corruption rejection without overwrite, actual offline image decode/alt text and blocking tampered stored bytes. JVM ZIP tests cover Unicode/relative names, traversal, normalized/case/parent conflicts, compressed/expanded/count/ratio bounds, truncation, stored-entry CRC and cancellation without deleting unrelated files. Native staging exercises API26 java.nio/ZIP compatibility. The first native ZIP test expected only our IllegalArgumentException; Android17's own earlier ZipException traversal rejection also correctly prevented extraction. The corrected assertion accepts either specific rejection and still requires empty staging; no platform protection was disabled.

Saved a separate installable internal checkpoint in `artifacts/checkpoints/phase5-media-boundary` with SHA-256 receipt. Public 1.2 APK/assets remain unchanged. This is storage/rendering/extraction boundary evidence, not a claim of completed attachments, SVG, native/Obsidian/Notion/Anki import workflows, recall controls, Pro integration or final release acceptance. See MEDIA_AND_ARCHIVES.md and PHASE_FIVE.md.


## Full native bundles — 2026-11-25

Full-library ZIP export/import is wired to Settings and actual ContentResolver I/O, with candidate preview/image counts, cancellation, activity recreation, verified raster media and conflict checking before publication plus again in the Room transaction. The first integration run passed 11 targeted Android tests per API26/API37. The expanded storage run passed **106 JVM tests and 32 targeted Android tests on each API26/API37**, zero failures/errors/skips (`phase5-bundle-storage-final.log`, 1m46s). Independent verifier required minimum 106/32 across two devices. Evidence is saved under `artifacts/verification/phase5-native-bundles`.

The new tests round-trip authored notes, unit assignments, maths, review snapshots and exact image bytes through a real content URI, clear the database/private fixture image, verify preview writes neither records nor images, recreate the activity, then confirm restoration. Cancellation and conflicting IDs leave existing data intact; edits made after preview are rechecked on confirmation. Incorrect declared image dimensions fail before preview/publication. Existing JSON/CSV/Markdown/BOM, repository migration-independent transactions, histories and idempotence tests remain included. JVM bundle tests cover historical deleted-source media, checksums, missing/unexpected payloads, unsupported manifest versions, caller-owned streams and cancellation.

After removing an unnecessary call to the empty ViewModel super.onCleared method flagged by lint, `:engine:test :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease` passed in 5m19s (`phase5-bundle-release-check.log`). Lint has zero errors and only the two reviewed existing warnings: API33 predictive-back attribute and programmatic-only WebView constructor. A separately named installable debug checkpoint and hash receipt are saved under `artifacts/checkpoints/phase5-native-bundles`. The public 1.2 APK is preserved. This is not final minified-artifact runtime acceptance or completion of external Markdown/APKG, selected-collection export, attachment controls, scoped recall, larger-library maintenance/performance or Pro work.


## External Markdown ZIP imports and local note links — 2026-11-25

The first integrated pass succeeded with **113 JVM tests and 14 targeted Android tests on each API26/API37** (`phase5-markdown-integration.log`, 4m18s). Added a Unicode normalization/case-resolution regression and ran the complete suite: **114 JVM tests and 91 Android tests on each emulator**, zero failures/errors/skips (`phase5-markdown-full-regression.log`, 7m29s). Independently verified totals with `scripts/verify_test_results.py`; saved reports/logs under `artifacts/verification/phase5-markdown-targeted` and `phase5-markdown-full`.

Final parser refinements cover `.markdown` links/wiki extension fallback and rejecting ambiguous existing unit names unless explicitly selected. The root note-navigation callback is remembered to avoid invalidating every rich reader on timer ticks. On this final source, engine tests plus the bundle/reader native suites, debug lint and debug assembly passed: **116 JVM tests and nine Android tests on each emulator**, zero failures/errors/skips (`phase5-markdown-final-check.log`, 2m24s). Evidence is preserved under `artifacts/verification/phase5-markdown-final`. Fresh lint has zero errors and the same two reviewed warnings (API33 predictive-back attribute and programmatic-only WebView constructor).

Coverage includes inline/reference images, literal plus and encoded/Unicode filenames, case/normalization, wiki aliases/embeds, folder mapping/unit selection, stable IDs, missing/ambiguous targets, preservation of code/escaped/math examples and rich internal-link labels, bounds and cancellation. Native tests import a synthetic Obsidian-style ZIP through ContentResolver, verify no preview publication, confirm unit/note/image bytes, and list unsupported CSV/missing attachments before cancellation. A real bundled WebView link click invokes only the native note callback and leaves the pinned document unchanged; executable and external navigation/resource tests remain in the suite. Full regression includes existing grading/timers, Room/history, scheduling, interruption/recreation and large-text study flows.

Saved `artifacts/checkpoints/phase5-markdown/Revispring-markdown-dev.apk` with a SHA-256 receipt. Public 1.2 APK hash remains unchanged. This checkpoint has no final minified-artifact runtime/visual acceptance, live Notion export or complete Obsidian plugin/database parity claim. Attachment controls, SVG/zoom, Anki adapters, selected-collection export, scoped recall, Pro integration, larger-library maintenance/performance and expanded final acceptance remain required under PHASE_FIVE.md.


## Image authoring, inspection and damaged-media recovery — 2026-11-25

The full image-authoring regression passed **120 JVM tests and 94 Android tests on each API26/API37**, zero failures/errors/skips (`phase5-images-accepted-full.log`, 8m24s; preserved XML under `artifacts/verification/phase5-images-full`). This preceded final native clipping/cutout/system-bar polish and the storage recovery correction. Final-source targeted verification passed **120 JVM tests and 20 Android tests per emulator**, zero failures/errors/skips (`phase5-images-recovery-verified.log`, 3m49s). Independent verification required two devices and minimum counts 120/20; reports/log/lint are under `artifacts/verification/phase5-images-recovery-final`.

The initial combined release-compilation/UI run hit Compose's default one-minute whole-test deadline for ImageStudyFlowTest on both emulators; the other 19 tests per device passed. Preserved failed evidence under `phase5-images-recovery-initial`. The image flow now has a three-minute whole-test budget for its three real activity/configuration recreations and WebView starts, with individual readiness assertions still bounded at 10–30 seconds. The verified rerun separates UI tests from release compilation. No app timeout or assertion was removed.

Coverage includes descriptions/Markdown injection boundaries, current-draft insertion during real asynchronous ContentResolver/private-image I/O, restored attachment state, offline image decode/metadata verification, native zoom/reset, recreation, 200% landscape, note reading and native/full-bundle restoration of corrupt bytes, incorrect metadata or missing content under an existing image identity. Verified good objects remain immutable. The repair changes no study records.

Opt-in capture via `scripts/capture_rich_math.py --suite images --serial emulator-5556` passed the image flow and saved one verified PNG plus APK/image hash receipt under `artifacts/verification/image-inspection-manual/20261125T114911028224-emulator-5556`. The final capture was visually inspected: diagram painted, Done/zoom controls visible, no underlying Back control in the cutout, and light system-bar icons on the dark theme. Earlier captures exposed a zero-height image despite successful decode and native WebView painting over the header; explicit measured viewport dimensions and both native/Compose clipping fixed them. Pixel guards now check image colour and visible header text using actual window-relative semantics bounds. Ordinary runs do not save screenshots.

Debug assembly and fresh lint passed. Lint has zero errors; reviewed warnings are the existing API33 predictive-back attribute, the programmatic-only WebView constructor and the String.toUri Kotlin convenience suggestion in the attachment picker. Real TalkBack/OEM acceptance and final expanded minified-artifact runtime acceptance remain separate gates. SVG, Anki adapters, selected exports, scoped recall, Pro integration and large-library maintenance/performance remain unfinished. See PHASE_FIVE.md.

`:app:assembleRelease :app:bundleRelease --console=plain` then passed separately in 16s (`phase5-images-release-final.log`). A separately named installable debug checkpoint and checksum receipt are saved under `artifacts/checkpoints/phase5-images`; no final expanded-release runtime acceptance is implied. The preserved public 1.2 APK remains byte-identical.


## Selected subject/chapter/collection bundles — 2026-11-25

Selected export is integrated into subject/chapter, quiz, flashcard/Q&A and note/sheet screens. Pure scope selection retains required parents, treats overlapping scopes as a union, rejects missing/empty selections and excludes unrelated linked content. History is opt-in; personal preferences/plans/timer reflections are excluded. The SAF picker saves its chosen scope/history before launch. Native tests cross the real ContentResolver/ZIP/media/Room restore boundary and verify a stale selection leaves an existing destination intact.

`:engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug` with BundlePortabilityTest, ExportSelectionUiTest and ImageAttachmentUiTest filters passed **125 JVM tests and 10 Android tests on each API26/API37**, zero failures/errors/skips (`phase5-selected-verified.log`, 2m29s; reports under `artifacts/verification/phase5-selected-targeted`). The first run exposed two incorrect test interactions/expectations: comparing a saved note against its pre-save timestamp and tapping the history label instead of its separately labelled switch. Corrected the fixture timestamp and targeted the switch with an explicit checked-state assertion; retained all content/identity/history assertions. Failed reports remain under `phase5-selected-initial`. Migrated attachment testing to Compose's supported v2 rule; its asynchronous restoration/insertion test passed.

The complete final-source regression then passed **125 JVM tests and 99 Android tests on each API26/API37**, zero failures/errors/skips (`phase5-selected-full.log`, 9m37s). Independent verification: `python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 99 --min-engine-tests 125`. Reports/log/lint are preserved under `artifacts/verification/phase5-selected-full`. Debug assembly and lint passed; the three reviewed warnings remain as recorded above, with no errors or disabled checks. No additional screenshots were taken for this phase.

`:app:assembleRelease :app:bundleRelease --console=plain` passed separately in 4m10s (`phase5-selected-release.log`). The copied development APK under `artifacts/checkpoints/phase5-selected-bundles` is 19,950,395 bytes, SHA-256 `578f2b2f9807dc998ed5e7bf452d6b481eae9ab79e94fc86a6c6d09684a1b976`; `apksigner verify --verbose --print-certs` verifies APK v2 with the development certificate. The preserved public 1.2 APK remains byte-identical. This remains a development checkpoint with unfinished Anki/SVG/scoped-recall/Pro/maintenance work, not expanded-release completion.

The exact copied APK above was installed with `adb -s <serial> install -r` and exercised using `python -X utf8 scripts/adb_smoke.py --serial <serial> --app-id com.studyapp.android.debug --adb <SDK adb>` on **both emulator-5554/API26 and emulator-5556/API37**. Both completed physical-coordinate selection, force-stop/process-death resume and all single/multiple/true-false questions with **3/3 points**. No screenshots or user-data clearing were used. Logs are beside the checkpoint and copied into `phase5-selected-full`. These are actual debug-artifact smoke results; minified runtime acceptance remains a later final-release gate.


## Native Anki collection reading — 2026-11-25

Read-only schema-11/schema-18 adapters and bounded Unicode/config reads passed 132 JVM tests plus 6 targeted native tests on each API26/API37, zero failures/errors/skips. Debug build/lint passed (`phase5-anki-database-primary-index.log`, 1m45s); evidence under `artifacts/verification/phase5-anki-database`. Independent databases now come from one fixture generation and compare all parsed notes/cards/models/deck paths. Tests cover large supplementary-Unicode rows without CursorWindow overflow, cancellation, NUL/type/duplicate/view rejection, disconnected records and unknown schemas. See ANKI_COMPATIBILITY.md for the Android 8 primary-index correction. This does not establish an app-level APKG import/export workflow.


## Plain SVG media integration — 2026-11-25

`:engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug` with ImageStorageTest, RichWebViewTest, BundlePortabilityTest, ImageAttachmentUiTest and ImageStudyFlowTest passed **139 JVM tests and 24 Android tests on each API26/API37**, zero failures/errors/skips (`phase5-svg-integration.log`, 5m4s). Independently verified 139/24 across two devices; evidence under `artifacts/verification/phase5-svg`. Debug/lint passed with the same three reviewed warnings and no errors. The first engine SVG run correctly exposed an unsupported CSS-variable acceptance gap; explicit dynamic-style rejection fixed it without removing the test.

Tests cover dimensions/units/viewBox/UTF-8 declarations, common local vector/math resources, scripts/foreign HTML/events/animation/URLs/styles/DTD/entities, cycles and expansion/depth/size/coordinate bounds. Android tests use actual storage and platform XML parsing, verify exact SVG bytes and repair, import a Markdown SVG ZIP then export/clear/restore it through a native bundle, and decode the image in the offline WebView. A Canvas pixel sample verifies the actual blue SVG drawing, not merely positive natural dimensions, without screenshots. Existing raster, attachment restoration/current-draft insertion, 200% landscape zoom/recreation and bundle history/conflict tests remain included.

Saved a separately named debug checkpoint and checksum receipt under `artifacts/checkpoints/phase5-svg`. Public 1.2 assets remain unchanged. This targeted phase is not a new full regression/minified-runtime/final expanded-release claim. APKG archive/app workflows, scoped recall, Pro integration and coherent maintenance/performance acceptance remain required.


## Shared Anki provenance and schema upgrade — 2026-11-25

Room schema 4 adds one shared anki_archives table through migration 3→4, preserving existing rows/chunks and the 1→2→3 migration chain. JSON format 4 adds original models/notes/common card fields/media-name mappings and optional native deck/card origins; versions 1–3 remain importable and cannot claim v4 provenance. Per-collection sharing removes hidden source metadata, while full backups preserve it. Original source media participates in native-bundle media enumeration. Large Flow decoding is dispatched off the UI thread.

`:engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug` with AnkiProvenanceStorageTest, DatabaseMigrationTest, LargePayloadTest, BundlePortabilityTest and AnkiDatabaseTest passed **142 JVM tests and 20 native tests on each API26/API37**, zero failures/errors/skips (`phase5-anki-provenance-final.log`, 2m2s). Reports/log/lint are saved under `artifacts/verification/phase5-anki-provenance`. Existing source/history bytes, multi-megabyte migration/chunks, transactional rollback, native bundles, immutable review snapshots, reopen/idempotence/source conflicts and new metadata references are covered. Debug/lint passed with the same three reviewed warnings.

The first Android run had 20 passing API37 tests but an API26 ADB pre-install API-level lookup failure and an empty report; Gradle incorrectly returned success. Preserved evidence under `phase5-anki-provenance-initial`. ADB then returned API26 normally, and the unchanged-source rerun executed all 20 tests on both devices; independent count verification prevents accepting that empty run. Earlier compile-time punctuation/test-fixture declaration errors were fixed before these results. No device data wipe or check suppression was used. APKG archive/app workflows remain unfinished; this is storage/protocol evidence, not an Anki feature-release claim.


## Complete common APKG app workflow — 2026-11-25

Final-source engine/debug/lint and targeted device verification passed **160 JVM tests and 9 native tests on each API26/API37**, zero failures/errors/skips (phase5-anki-workflow-final.log, 7m52s). Filter: AnkiFilesTest, AnkiExportTest, AnkiImportUiTest and BundlePortabilityTest#realAnkiPackageImportsRecreatesReimportsWithoutResetAndBacksUpOriginalsImagesAndHistory. Independent count verifier: python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 9 --min-engine-tests 160. The earlier 159-engine/6-device export + rich-math run passed on both devices, including restored picker options, actual SAF output, 200% landscape editing, physical taps and historical snapshots. Current HTML fidelity corrections then passed the final 160/9 workflow suite.

Actual Android-generated legacy/current/progress APKGs also passed official Anki 26.9.4 reimport on both devices: 8 GUID-preserved notes, 13 correctly counted/rendered cards, exact literal/maths/cloze fields, exact PNG/SVG bytes and the explicit progress tuple only in progress mode. See ANKI_COMPATIBILITY.md for commands, independently discovered whitespace fixes, intermediate failed tests and boundaries. Evidence: artifacts/verification/phase5-anki-workflow and artifacts/verification/anki-android-export. New development checkpoint: artifacts/checkpoints/phase5-anki. No new full regression or minified runtime acceptance is claimed by this targeted checkpoint. Remaining phase-four/five work stays required.


The exact Anki checkpoint APK is 19,908,626 bytes, SHA-256 e8639af062f081fa0e9b5e7ca1f88563c193eed9f451751fdbe96d59c87da69b, source 29615b8. APK v2 signature verification passed with the development certificate. Physical-coordinate quiz smoke on both API26/API37 retained selection across force-stop/process death and completed all three question types with 3/3 points. No user device/data was touched; fresh-install acceptance used only explicitly checked disposable emulators and the debug application ID.

Initial smoke attempts exposed a harness precondition (existing test subjects hide the empty-library sample button), and one overlapping retry interfered with another script. The overlapping runs were discarded. The API37 cold process then took 18.6 s to its first draw, and querying navigation before Android reported launch completion caused a further timeout/null accessibility root. The driver now uses am start -W before hierarchy/control checks. Its unchanged physical-selection/restart/result assertions passed. A single diagnostic screenshot confirmed a readable, healthy Sky-dark library. This is debug software-emulator evidence, not a passing minified startup benchmark; final performance acceptance remains required. Logs/receipt/diagnostic image are with the checkpoint. Public 1.2 APK checksum remains unchanged.


## Scoped recall engine, coherent snapshots and additive storage — 2026-11-25

Engine167 tests pass. :engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug filtered to FeatureSettingsStorageTest, DatabaseMigrationTest, LargePayloadTest and AnkiProvenanceStorageTest passed13 actual tests on each API26/API37, zero failures/errors/skips, in2m17s (phase5-recall-storage-verified.log). Independent report verification required13 tests per device and 167 engine tests. Evidence is under artifacts/verification/phase5-recall-storage.

Covered typed scope/inheritance/ancestor and global pause/archiving, calendar recurrence/DST/weekday boundaries, separate snooze/notification options and claims, effective fixed eligibility with untouched adaptive state and Again retry, stale policy/preset changes, exact JSON/full database restore/reopen, moves without progress reset, deleted-scope pruning with retained history, invalid import rollback, durable duplicate-claim rejection and schema4→5/older migration chains with byte-preserved source rows/chunks. The scope browser and background notification adapter are not yet integrated; Pro preset storage does not establish finished preset UI or billing.

The first storage run hit INSTALL_FAILED_ALREADY_EXISTS because exact-APK smoke had manually installed the debug app; the new Android test engine returned Gradle success despite executing no tests. That result is rejected and preserved under phase5-recall-storage-installer-failure. After that runner finished, only com.studyapp.android.debug and its test package were removed from the two verified disposable emulators, and the unchanged-source rerun executed all13 tests per device. No user device or production app was cleared. The earlier engine fixture that rejected version5 was updated to reject unsupported version6 after format5 was introduced; previous-format input remains tested.


## Scoped recall UI and durable reminders — 2026-11-26

The full current-source regression passed **173 JVM tests and all129 Android tests on each API26/API37 (16KiB pages)**, zero failures/errors/skips. Command: :engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug --console=plain (phase5-scoped-recall-full.log,8m6s). Independently checked both129-case XML reports and173 engine cases. Reports/counts/log/lint are preserved under artifacts/verification/phase5-scoped-recall-full. This covers existing authoring/grading, timers, interruptions, media, imports, backup/restore, data integrity and UI flows alongside the new scope controls.

The preceding targeted UI/reminder/storage run passed172 engine tests and13 Android tests per device, followed by173 engine tests and27 migration/Anki/bundle/storage tests per device. Their counts were independently checked; intermediate connected XML was overwritten by subsequent Gradle runs, so the final129-case reports are the retained comprehensive source evidence. The first UI run could not execute because both emulators had shut down overnight. Both were rebooted without data wipes, boot completion was checked, API37 page size was confirmed16384, and actual tests then ran. No disconnected/empty run was accepted.

Settings → Recall schedules browses type/subject/unit/collection/item scopes; context shortcuts are available from content screens. Pause/inclusion/recurrence/notification/time/snooze edits survive activity recreation and reject stale saves. A real UI flow verifies ancestor pause beats child inclusion, invalid intervals disable Save, saved fixed-time settings survive, and scoped review records the effective due date while retaining adaptive progress. Again retains its short retry. Native posting tests verify pause suppression, resume delivery, duplicate prevention, planning reminders with recall paused, concurrent claim serialization and future-plan scheduling.

Reminders use durable Room claims, one digest, at least30minutes spacing and at most4 per local day. Quiet-hour slots move to the quiet end; content becoming due after today's reminder slot waits for the next daily slot. Daily-limit exhaustion retains tomorrow's wake-up. Background work is recomputed after content/settings/permissions, boot and clock/zone changes. Delivery claims and device grants are excluded from backups; historical imports suppress same-day replay. Android can delay inexact work; no exact-time/OEM guarantee is claimed.

Suspended/buried Anki cards now receive persistent per-card pauses and retain native scheduling metadata for explicit resume. Old v4 JSON/Room upgrades add pauses only where there was no existing native schedule, preserving user-established progress. Migration tests read supplementary-Unicode chunked originals without changing original bytes or existing progress. Progress APKG export maps an explicit native pause to Anki suspension; fresh export starts unsuspended. Actual Android legacy/current/progress files are now captured through platform test storage before APK cleanup. Official Anki26.9.4 reimport independently passed both devices' captured outputs, including exact fields/GUIDs/images/card counts/progress and the suspension flag; evidence under phase5-scoped-anki-export and anki-android-export/scoped-api26/scoped-api37.

This is completed scoped-recall verification, not completion of the entire expanded release. Pro conveniences, automatic-backup adapters, coherent reclamation/larger-library benchmarks, final minified runtime and publication gates remain required.


## Presets, bulk collections and verified backup conveniences — 2026-11-26

:engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug filtered to AutomaticBackupsTest, ConvenienceStorageTest and ConvenienceUiTest passed176 engine tests and9 Android tests per API26/API37, zero failures/errors/skips (phase4-conveniences-verified.log,1m9s). XML/log/lint reports are retained under artifacts/verification/phase4-conveniences. Tests cover mixed batch move/delete with stable progress/history, stale/wrong-destination rollback, preset configuration snapshots in attempts, preset and bulk-dialog recreation and actual navigation, full native ZIP/media read-back, retention only after verification, failed/corrupt/new backup cleanup, undeletable old-file retry tracking, folder changes, revoked access and unrelated-file preservation.

The backup algorithm tests inject a document boundary backed by real ZIP/Room/private image storage, rather than granting a real system tree. Production uses Storage Access Framework and persisted user grants. A real Downloads/documents-provider folder/persistence smoke remains required; these tests do not establish every provider/cloud service works. No study data, folder grant or purchase receipt is sent to a backend.

The first convenience storage class did not execute because its setup method inferred a LearningEvent return type; explicitly returning Unit fixed the JUnit contract. The first UI run executed all9 cases but failed2 interactions: attempting root navigation from a detail route and selecting a chapter before opening its picker. Correct Back/picker steps fixed the tests while preserving configuration/progress assertions. The final9-case result above passed. These are targeted phase results, not the final expanded-release or live billing acceptance.

### Real Android folder-provider backup check — 2026-11-26

On API37, the real DocumentsUI folder picker granted a new disposable Downloads subfolder. A second manual backup succeeded after process restart without requesting the folder again. Three further runs with retention three left exactly three readable CRC-valid ZIPs; the unrelated sentinel file remained byte-for-byte intact. Every run completed the production read-back comparison with no pending writes/errors. Evidence: `artifacts/verification/automatic-backup-saf/receipt.json`, final DataStore state and actual ZIPs. This verifies the local Android provider, not arbitrary cloud providers. The signed conveniences checkpoint and SHA-256 are in `artifacts/checkpoints/phase4-conveniences/`.

### Purchase preparation — 2026-11-26

Debug assembly, Android-test assembly and lint passed (zero lint errors, eight existing warnings), followed by 179 JVM tests and 11 targeted Android tests on each API26/API37 device, with zero failures/errors/skips. Independent XML verification rejected empty suites. Targeted tests include conveniences plus encrypted cache reopen/tamper/oversize/clear and a beta purchase-disabled check. RSA fixtures use ephemeral test key pairs and reject non-purchased raw states, wrong app/product, multiple/quantity products, bad signatures and malformed receipts. Evidence: `artifacts/verification/phase4-billing/`. No real Google Play purchase, pending payment or refund has been performed; live gates are in PLAY_BILLING.md.

### Coherent cleanup and 10,000-card acceptance — 2026-11-26

180 JVM tests pass. The corrected targeted native run passed all five cases on both API26/API37, zero failures/errors/skips, independently verified from XML. Four cleanup cases cover historical image survival after source deletion, persistent/shared editor pins, publication before import commit, released-orphan cleanup, corruption failing closed, coherent chunk reclamation and delayed decoded collectors. The fifth imports 10,000 cards and 10,000 schedules, closes/reopens Room, edits without resetting any state, performs a full ZIP read-back equality check and cleans obsolete payloads. The fixture is 8,136,316 JSON bytes; JVM JSON/CSV/queue round trip took464ms.

Measured emulator milliseconds (API26 / API37): import1974/2693; reopen snapshot492/676; edit preserving all progress2115/2822; ZIP backup940/1892; ZIP read-back643/1178; cleanup803/1401. These are development measurements, not physical-phone performance guarantees or timing pass thresholds. Raw benchmark JSON, logs and XML are retained under `artifacts/verification/phase5-maintenance/`.

The first compile identified an attachment test helper missing the newly mandatory owner argument. SDK source isolation then needed AGP9's Kotlin source directory DSL rather than the Java source directory DSL; corrected using the official built-in Kotlin migration guide. The first native attempt ran four successful cleanup cases per device but the benchmark was a JUnit initialization error because its inferred return type was Int. Explicit Unit fixed that contract; the final five-case run above actually executed the benchmark. No failed/empty run is counted as acceptance.

The no-billing source set removes the Play SDK/transport dependencies from beta and free builds. The rebuilt default merged manifest has neither INTERNET nor BILLING permission. Full regression, paid-adapter compile and final minified runtime/visual delivery still follow.

The enabled paid source set separately passed `:app:compileReleaseKotlin` with billing enabled, private beta disabled and an ephemeral valid RSA public verification key (49s, phase4-paid-adapter-compile-fixed.log). No private key was written and no Play service or transaction was invoked. Gradle now validates RSA key structure; explicit imports avoid the Gradle Java extension shadowing the Java package. This compile is not a live billing acceptance result.

### Final minified JNI finding — 2026-11-26

The first signed 1.3 candidate passed debug regression but its actual Android8 modern-APKG picker import triggered a native abort. DropBox identified JNI field lookups for ZstdInputStreamNoFinalizer.srcPos/dstPos after R8 renamed/removed private fields. The AAR did not preserve this boundary sufficiently. Added an explicit keep rule for com.github.luben.zstd classes/members, as required for native reflection. The initial candidate is not a publishable artifact. Rebuild and exact-package import/export checks follow; debug success alone did not establish minified native compatibility.

Upstream zstd-jni documents that its Java classes cannot be renamed/minimized because native linkage depends on their names: https://github.com/luben/zstd-jni/blob/master/README.md . The local keep rule preserves members too, including private srcPos/dstPos fields shown by the actual minified crash.

## Final 1.3 beta delivery — 2026-11-26

Full regression passed 180 engine cases and 145 Android tests per API26/API37, zero failures/errors/skips. Debug/minified release/AAB build passed in 14m19s. The release-only JNI rule rebuild passed in 3m6s. Final signed APK SHA-256: `7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9`,5,064,746 bytes, source 9e4aa43. Both installed APKs match these bytes. All exact fixed-APK baseline/provider/timer stages passed; modern Anki and Markdown/image imports passed on both devices, and official Anki reimported the minified APK's actual compressed export with original identity/maths/exact PNG. Actual API26 full backup contains v5 data/history/provenance and three verified images. Dark/Forest and light/Sky readers were inspected with painted content. Signature, permission, native16-KiB alignment and unsigned-AAB checks pass.

The first minified candidate's zstd crash was fixed before publication; debug tests alone were insufficient. The initial light capture caught an unsettled WebView frame; reopening/settling produced the complete image/equation/link. The backup-status checker initially needed to scroll below the fold, and a transient export toast was replaced with verification of actual provider bytes in the physical harness. Final pass evidence is in artifacts/verification/revispring-1.3-final and the associated input/backup/visual receipts. Complete artifact/source/commands/limits are in RELEASE_1_3.md.

Published v1.3.0-beta.1 to the existing binary-only GitHub download repository. Anonymous download and GitHub asset digest match the exact tested APK. The public 1.2 APK/assets are preserved unchanged. No source, signing key, credential, Play upload or live purchase was published/performed.

### Phase Six workspace checkpoint — 2026-11-26

201 JVM tests and 10 focused Android tests per API26/API37 emulator passed, zero failures/errors/skips. Debug APK/test APK assembly and lint passed (0 errors; existing warnings retained). Room 5→6 is additive; v6 JSON/workspace and v2 binary bundles preserve exams, audio playlists and verified attachment descriptors. WAV/PDF native inspection, hash tamper/repair, cancellation, stale plans and analytics recreation were exercised. Audio playback/recording and later Phase Six features are not covered by these results. Evidence: artifacts/verification/phase6-workspace; logs/phase-six.

### Phase Six audio/exam integration checkpoint — 2026-11-26

201 JVM tests and 21 Android tests per API26/API37 emulator pass, zero failures/errors/skips. Debug/test APKs build; lint passes with 0 errors and 10 warnings. Actual ExoPlayer playback advances with the activity stopped, seeks, changes speed/repeat/track, preserves explicit reconnect/resume and resets a completed track. Controller-supplied URIs cannot override verified private paths. Native WAV/PDF inspection includes tamper/repair metadata preservation and cancellation. A binary audio bundle round-trips original bytes, listening notes, bookmarks, subject/unit and playlist order into a playable restored private path. Tests cover denied Android microphone permission, independently tested permission guards, finalized/idempotent recovery, invalid drafts and destination failure. Recovery fixtures contain synthetic WAV bytes, not a real recorded microphone sample.

Playlist ordering/text/bookmark edits and exam syllabus edits survive recreation. Exam proposals are reviewed/applied and cannot duplicate existing tasks; transport and authoring updates preserve each other. Two explicit API37 screenshots were visually inspected: audio library and an authored exam, Sky palette in dark mode; visible text/control spacing and contrast look sound with no obvious clipping. This is a focused phone-size check, not complete accessibility/tablet/physical-device acceptance. Evidence: artifacts/verification/phase6-audio, including native XML and visuals; logs/phase-six/20261126-191258-929-phase6-media-restoration-verified.log.

This is an intermediate 1.4 development checkpoint. Advanced assessment/cards, audio cards, PDFs beyond attachment inspection, shared recovery/indexing, BYOK, remaining appearance/navigation/workspace improvements and final minified artifact regression remain required. No 1.4 APK has been publicly released. The verified 1.3 release remains unchanged.

### Audio backup boundaries — 2026-11-27

202 JVM tests and 16 focused Android tests on each emulator (API26/API37) pass with no failures/errors/skips; debug/test assembly and lint pass. The current transport position is flushed before manual/automatic backup. Regular five-second transport checkpoints no longer create new whole-workspace payload versions. Native read-back includes the original audio and checkpoint position, plus images; previous verified backups remain protected on failed write/read-back/retention. JSON preview warns about absent binary references and distinguishes included audio/PDF files. Equal content-addressed audio with another display name remains compatible; incompatible descriptors reject. Evidence: artifacts/verification/phase6-backup-boundaries. A private debug checkpoint is retained at artifacts/checkpoints/phase6-audio, clearly marked incomplete; it is not a public 1.4 release.

### Advanced assessments checkpoint — 2026-11-27

220 JVM tests and 27 focused Android tests on each API26/API37 emulator pass, with zero failures/errors/skips. Debug/test APK assembly passes; lint reports 0 errors and 9 warnings. Numerical tolerances, normalized text blanks, stable matching, ordered responses, pending descriptive grading, append-only self-assessment history, passages/cases and CSV v2 are covered. Native checks exercise all five response controls, authoring/recreation, immediate typed-response navigation, original completion snapshots, legacy quiz flows, large payloads and offline rich maths. A single API37 Sky/dark completion screenshot was inspected: pending status, original-snapshot toggle, answer review and wrapping are legible without visible clipping. This is limited visual evidence, not complete device/accessibility acceptance.

Evidence: artifacts/verification/phase6-assessment; successful log logs/phase-six/20261127-104050-850-advanced-assessment-controls-native.log. Written scores remain explicitly self-assessed and excluded from objective accuracy; unassessed written answers cannot pass an exam or become automatic wrong-answer reviews. Original attempts stay immutable. Earlier test-helper/control failures were corrected before this passing run. This private checkpoint does not establish the later flashcard/PDF/BYOK stages or a final minified 1.4 release.

### Native cloze/reverse/template/typed cards checkpoint — 2026-11-27

228 JVM tests and 12 focused Android tests per API26/API37 pass, zero failures/errors/skips; debug/test APK assembly and lint pass. Native coverage includes grouped stale-safe writes, unrelated-edit preservation, removed cloze schedules with retained history, typed-policy schedule reset and historical comparison, authoring/recreation and the existing note/Q&A/focus/reflection/study flows. Source/rendered consistency, stable variants, bounded templates, Unicode comparison, CSV v1/v2 and JSON history are covered by engine tests. The preceding broader run also exercised content repository/portability, but was not accepted because its typed-switch test helper failed. The corrected focused run above is the accepted checkpoint.

Android instrumentation first caught an ICU regex initialization error that the JVM accepted; closing-brace escapes fixed it before acceptance. Then the typed-switch helper was corrected to use its accessibility label. Evidence: artifacts/verification/phase6-native-cards; logs/phase-six/20261127-111132-718-native-cards-controls-verified.log. One API37 Sky/dark typed-entry screenshot was inspected: prompt, retained answer and reveal action are readable and unclipped. Its captured painted frame is before reveal, so it is not visual proof of the revealed guidance (the guidance is asserted by native semantics tests). Image occlusion, audio cards, PDF/BYOK/other remaining Phase Six scope and exact final minified verification remain required. No public 1.4 release is implied.

### Audio flashcards checkpoint — 2026-11-27

232 JVM tests and 16 Android tests per API26/API37 pass, zero failures/errors/skips. Debug/test APK build and lint pass (0 errors, 9 warnings). Actual Media3 playback applies a stored 2–4 second excerpt, ends at its clip boundary and explicitly resumes a separately saved six-second library position. Late transport writes cannot overwrite that held queue. Controller URI/clip substitutions are ignored; historical clips still resolve after source edits. Selected deck/history ZIP restore verifies original WAV bytes and cue definitions without needing a surviving audio note. Original background playback/seek/speed/repeat/reconnect/completion, playlist/bookmark/microphone-denial UI and native cloze/template/typed storage/UI checks also pass.

Authoring tests reject out-of-duration bounds, retain edits through recreation, never autoplay a newly opened card and pause its excerpt after rating. One API37 Sky/dark audio-card screenshot was visually inspected: prompt, labelled replay/pause and duration fit without visible clipping. The painted frame is before reveal; the revealed answer and saved review are asserted separately by native tests. Evidence: artifacts/verification/phase6-audio-cards; logs/phase-six/20261127-112245-546-audio-cards-native.log. Synthetic WAV playback is not a physical microphone/audibility/OEM check. Native audio exports explicitly disclose that ZIP includes the entire source recording and Anki omits audio cues. The preserved 1.3 APK SHA remains 7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9. Image occlusion and other remaining Phase Six acceptance are still required; no final/public 1.4 artifact is claimed.

### Native image occlusion and large-group editing checkpoint — 2026-11-27

240 JVM tests and 20 Android tests per API26/API37 pass with zero failures/errors/skips. Debug/test APKs build; lint passes with 0 errors and 9 warnings. Native pixel checks verify opaque region bounds, unchanged outside pixels and unchanged original bytes; answer-only edits reuse masks, geometry changes regenerate them, cancellation and unsupported SVG leave the original intact. Cleanup and a fresh private-storage ZIP restore preserve original/masked images, including absent variants and historical faces. Actual image-result-contract import, accessible numeric bounds, image description and draft recreation save two native cards. Anki engine export includes both rendered image faces and warns about flattened authoring metadata.

The 100-variant editor asserts its actual saved-state bundle stays below 400 KB, recreates the activity and saves all variants. Its first run exceeded the 30-second save wait: repeated cloze parsing compiled regexes even for plain child text. A shared regex, plain-text fast path and bounded/thread-safe 16-source parse cache fixed the same native case without increasing the timeout; concurrent alternating-source tests protect isolation. Existing flashcard/audio-card, note/Q&A/focus/reflection, image attachment and large-font/landscape/zoom reader regressions also pass.

One API37 Sky/dark authoring screenshot was inspected with a synthetic green diagram: selected mask, region chips, bounds, answer and adjustment controls are visible and legible. This is an instrumented editor harness using the real theme, not full physical-device/tablet acceptance. Evidence: artifacts/verification/phase6-occlusion; successful log logs/phase-six/20261127-115039-023-image-occlusion-cloze-performance.log. Shared trash/undo/draft recovery, PDF workspace/print, BYOK, remaining product work and final minified acceptance remain required. No public 1.4 release is claimed.


### PDF reader checkpoint — 2026-11-27

246 JVM tests and 16 focused Android tests per API26/API37 emulator pass, zero failures/errors/skips. Debug/test APKs build and lint passes (0 errors, 10 warnings). Native checks cover three-page rendering and bounded crops, original-byte export, hash tamper/repair/cancellation, fresh binary restore with annotations/bookmarks, stale annotation/details writes, idempotent excerpt-to-note/card creation and recall schedules, serialized last-page checkpoints and recreation. Source-page links navigate via a test-only DOM click into the native reader; this is not a physical-link-tap accessibility claim.

Android17 returned whole-page text with no run geometry and selectContent returned unresolved indices plus unrelated text. Bounded search geometry now selects complete lines touching the region; native assertions include the title, exclude the distant paragraph and return no text for an empty area. A delayed extraction cannot overwrite a changed selection/excerpt. Android8 retains cropped-image/manual-text fallback. Existing card maths preview/large-font landscape recreation regressions pass after restoring the saved preview-open flag and recomputing faces off-thread.

One API37 Sky/dark screenshot of page three was visually inspected: PDF title/text/diagram, page navigation, zoom/bookmarks and collapsed study tools fit with no visible clipping. It does not establish complete tablet, TalkBack or physical-device acceptance. Evidence: artifacts/verification/phase6-documents; logs/phase-six/20261127-154907-609-documents-lines-race-verified.log. Printable exports and other required Phase Six stages remain unfinished; no final/public 1.4 release is claimed.


### Printable study content checkpoint — 2026-11-27

252 JVM tests and 17 focused Android tests per API26/API37 emulator pass, zero failures/errors/skips. Debug/test APKs build and lint passes (0 errors, 10 warnings). Notes/revision sheets, bounded deck/Q&A/quiz ranges, separate answers/hints and all assessment keys are covered. Oversized worksheets reject without silently dropping items; paper formatting retains offline maths/private images and removes interactive links.

Both emulators drive actual Android Save as PDF and Downloads selection, reopen the written PDF, check original blue-image pixels and centred matrix glyphs, and retain the PDFs as evidence. API37 also verifies extracted title text. Cancellation, source recreation/disposal, live image pins and release after preview closure, missing/excessive-image rejection, interrupted-process pin recovery, original image bytes, normal note controls/recreation and rapid double-tap handling pass. The saved preview remains an owner until closed; it must not lose its images merely because the print job finished.

Earlier native runs were not accepted: helpers needed framework-created callbacks, isolated newer PDF types for API26 reflection, stable popup/touch selection, direct command arguments and completed system page-preview readiness. Activity destruction can abandon an adapter without onFinish; the app now cancels pending layout/write, finishes idempotently and releases resources itself. Do not claim a print continues through every activity recreation.

One API37 Sky/light screenshot was visually inspected: white-paper note text, rendered fraction, notice and wrapping print/close controls are legible and unclipped. The API26 system preview was also inspected during debugging, showing its matrix and original blue figure; this does not establish physical-printer/OEM/tablet acceptance. Evidence: artifacts/verification/phase6-printing (including actual PDFs and SHA receipt); logs/phase-six/20261127-172721-570-print-storage-ui-accepted.log. Shared recovery/indexing, BYOK, remaining product work and final minified acceptance remain required. No public 1.4 release is claimed.


### Search and connected-content checkpoint — 2026-11-28

270 JVM tests and 16 focused Android tests per API26/API37 emulator pass, zero failures/errors/skips. Debug assembly and lint pass (0 errors, 10 warnings). Coverage includes phrase/Unicode/unmatched search, the last answer in a 10,000-card deck, explicit memory-budget rejection, inherited/direct tags, stale-edit rollback, unchanged learning schedules, full JSON restore and sharing exclusions, canonical relationships/backlinks and bounded graphs. Native checks retain queries, tag drafts and relationship targets through real activity recreation, persist favourites/pins/recent history, open content directly and maintain chapter/subject navigation after selecting All. Reviewed missing-shortcut cleanup rechecks restored sources transactionally and preserves authored metadata.

Individual native JSON exports now use the same metadata-preserving selection path; text/Anki exports disclose unsupported unified tags/relationships. Original Anki provenance tags remain separately preserved and are not yet unified editable tags. Related ranking and graph projection run off the UI thread. Search includes definition/answer/hint/sidecar text, not binary PDF page text, OCR or audio transcription.

Existing workspace/storage tests and real Android Save as PDF checks also pass on both devices, including reopened math/image output and print cancellation/recreation. Earlier runs are not accepted: system error overlays, off-screen result assumptions and stalled global idle waits were diagnosed. Disposable emulators retained their data through renderer restarts; native recreation checks now verify destruction plus a distinct resumed activity directly. Tests run after lint and one emulator at a time, avoiding CPU competition. Discovery may log property timeouts for a paused non-target device; complete selected-device JUnit reports establish the passing result.

One API37 Sky/dark concept-map image was visually inspected with all five nodes/labels visible, legible controls and no error/success overlay. This is limited emulator evidence, not complete TalkBack/tablet/physical-phone acceptance. Evidence: artifacts/verification/phase6-knowledge, including per-device XML, engine reports and visuals. Passing logs: logs/phase-six/20261128-111851-993-knowledge-api26-recreation-direct.log and 20261128-112030-420-knowledge-api37-recreation-direct.log; production build/lint: 20261128-110919-131-knowledge-build-lint-serial.log; final test-source lint: 20261128-112222-346-knowledge-final-test-lint.log. A private debug APK is saved under artifacts/checkpoints/phase6-knowledge. The public 1.3 APK remains unchanged (SHA256 7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9).

Payload trash/restore, duplication, authoring undo/draft journals, BYOK, remaining appearance/usability work and full final minified release acceptance remain required. Recovery/BYOK preparation notes are design records, not implemented features. No public 1.4 release is claimed.


### Weekly evidence comparison — 2026-11-28

274 JVM tests pass with zero failures/errors/skips; debug/test APK assembly and lint pass. Four new engine tests cover unequal denominators and percentage-point changes, missing/one-sided evidence, invalid/gapped day sequences, local week boundaries across a 25-hour daylight-saving day, future-attempt exclusion and duplicate quiz-log exclusion. Weekly comparisons keep objective accuracy, self-rated recall, written responses and focus separate; today is explicitly partial. No evidence is not converted into 0% retention, and no knowledge-retention probability is claimed. This derived view changes neither storage formats nor schedules/history.

One focused analytics UI check on each API26/API37 passes: comparison labels, day selection, real recreation and the existing subject self-rating/accuracy separation. An initial modern-device run failed because its older helper tapped a composed control without first scrolling it into view; the corrected helper requires display visibility before a real tap. Passing logs: logs/phase-six/20261128-113321-143-phase6-learning-trends-api26.log and 20261128-113428-115-phase6-learning-trends-api37.log. Build/lint log: logs/phase-six/20261128-112616-194-learning-trends-build.log; final test-source lint: 20261128-113522-185-learning-trends-final-lint.log (0 errors, 10 warnings). Evidence: artifacts/verification/phase6-learning-trends. This narrow check supplements the prior 16-per-device knowledge/printing checkpoint; it is not a new full-device regression or visual acceptance claim.

The reusable scripts/run_device_checks.ps1 validates the two named disposable emulators, targets them sequentially, sleeps the inactive display while retaining ADB discovery, restores screen/serial state and retains/verifies both JUnit reports. Run engine/build/lint checks first and keep source files unchanged until all live Gradle tasks finish. All remaining Phase Six features and final minified artifact acceptance remain required.


### Independent collection copies — 2026-11-28

282 JVM tests and 21 focused Android tests on each API26/API37 emulator pass, zero failures/errors/skips; debug/test APK assembly and lint pass (0 errors, 10 warnings). Copy quizzes, decks, notes/sheets and Q&A from Organize. Fresh IDs include structured answer options/blanks/matching items, shared passage identities and native groups. Grading maps/order, authored content/configuration and active native variants retain their meaning. A 10,000-card copy, typed/audio cues, direct tags/internal relationships, missing-reference identity protection and explicit Anki flattening are covered. Personal history/shortcuts/overrides are excluded; original content and schedules remain unchanged.

A persisted operation UUID also names the new root. A request-bound receipt commits with content, fresh schedules and metadata. Replays return the existing result, reject changed requests and do not resurrect removed copies. Native tests close/reopen an actual file database, edit the original and replay the committed request. A late metadata-limit error rolls back definition, schedules and receipt. Another UI check locks the Room writer, submits a copy, recreates and resumes a distinct activity while the save waits, then releases storage and checks exactly one result in its reader. Draft names survive ordinary recreation. Bounded private receipts round-trip full backups, preserve insertion order through clock rollback and stay out of sharing exports.

The suite also repeats search/relationship/tag/shortcut/chapter navigation, weekly analytics and workspace preservation. Passing logs: logs/phase-six/20261128-120617-712-phase6-duplication-api26.log and 20261128-120806-777-phase6-duplication-api37.log; build/lint: 20261128-120227-547-duplication-identity-reopen-build.log. Evidence: artifacts/verification/phase6-duplication. One API37 Sky/dark copy-dialog capture was visually inspected: source, copy boundaries, name and both actions are legible and unclipped. This is limited emulator evidence, not complete tablet/TalkBack/physical-device acceptance.

The initial engine Anki fixture was corrected to valid numeric Anki identifiers while keeping strict validation. No source archive/history is altered by a copy; imported Anki copies intentionally omit original provenance and disclose it. See CONTENT_DUPLICATION.md and ADR 042. Shared payload trash/restore, authoring undo/draft journals, BYOK, remaining product work and final minified release acceptance remain required; no public 1.4 release is claimed.


### Typed Trash and restoration checkpoint — 2026-11-28

299 JVM tests and 26 focused Android tests on each API26/API37 emulator pass, zero failures/errors/skips. Debug/test APK assembly and lint pass (0 errors, 10 warnings). All 13 content kinds have bounded non-recursive snapshots and guarded restore/purge, with original definitions/schedules/IDs/history preserved. Trash holds 100 deletions without automatic expiry; bulk overflow is atomic. Missing parents require explicit recreation, current parent names stay, changed chapter/playlist memberships are skipped and reported, and native source/ID conflicts reject rather than overwrite.

Room tests cover real file database reopen/replay, an injected late workspace-write rollback, bulk capacity rollback, 10,000-card recovery, soft-deleted image retention and fresh ZIP bytes, post-purge cleanup, and real activity recreation for restore/permanent-removal controls. The corrected test fixtures compare unordered SQL rows by identity and preserve unrelated notes. Retained reports/visuals: artifacts/verification/phase6-recovery-accepted. Passing native logs: 20261128-125713-070-phase6-recovery-accepted-api26.log and 20261128-125922-969-phase6-recovery-accepted-api37.log. Build/lint: 20261128-125124-003-recovery-acceptance-build.log. Two API37 Sky/dark captures were visually inspected, readable and unclipped.

See CONTENT_RECOVERY.md and ADR043. Remaining: audio queue deletion integration, broader active-operation/media/provenance recovery checks, legacy callback hardening, authoring undo/private draft journals, BYOK, further accepted product work and final minified artifact acceptance. This is a private development checkpoint; public 1.3 is unchanged.

Final recovery test-source lint: `logs/phase-six/20261128-130159-280-recovery-final-lint.log`, successful; 0 errors, 10 existing warnings. Protected 1.3 APK SHA256 rechecked unchanged: `7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9`.


### Audio deletion integration — 2026-11-28

The background Media3 service now reconciles deleted library sources and cues from Room invalidation, rechecks current storage before acting on delayed snapshots, and avoids applying a stale reconciliation after a newer queue change. Deleting the active source pauses the remaining queue; deleting a queued source preserves current playback. Empty queues clear the durable transport checkpoint. Restoration does not initiate playback. Historical saved audio excerpts remain resolvable through their retained evidence.

299 JVM tests remain passing; debug/test APK assembly and lint pass (0 errors, 10 warnings). 18 focused Android tests pass on each API26/API37 emulator, zero failures/errors/skips. The suite includes real local ExoPlayer background playback, current/queued deletion, subject deletion, checkpoint reconciliation, restoration without autoplay, historical clipped audio, and repeated recovery/storage regressions. It supplements the earlier 26-per-device recovery/UI checkpoint; these overlapping suites are not a full-device regression or physical audibility test. Build: 20261128-130422-029-recovery-audio-build.log. Native: 20261128-130713-851-phase6-recovery-audio-api26.log and 20261128-130924-817-phase6-recovery-audio-api37.log. Retained reports: artifacts/verification/phase6-recovery-audio.

Further recovery interruption/media/provenance acceptance, legacy callback hardening, authoring undo/private draft journals, BYOK, remaining accepted product work and exact final minified release acceptance remain required. Public 1.3 remains unchanged.


### Recovery interruption and provenance hardening — 2026-11-28

299 JVM tests remain passing. 27 focused Android tests pass on each API26/API37 emulator, zero failures/errors/skips. Subject/chapter/quiz/collection/note and child deletion confirmations now keep small saved IDs and the receipt observer composed before source-unavailable guards. The current owner completes navigation after a committed deletion; ViewModel actions no longer call a destroyed screen's delete callback. Bulk move/delete blocks repeated submissions and follows committed collection state to clear the current selection, including recreation during a blocked writer. Destination controls stay fixed during a pending move.

New native checks hold the Room writer, submit reader deletion or restoration, destroy/recreate the activity and release the transaction. They verify one saved deletion/restore and completion in the current owner. Missing parents reject without writes until the explicitly labelled recreation checkbox is selected; its state survives recreation. Bulk deletion closes with zero selected items, preserving unselected content and schedules. Existing preset/move/copy/search/relationship flows are repeated.

Original Anki archives remain reachable while a subject is in Trash, survive cleanup and a fresh binary backup/restore, retain complete deck/card/provenance values and exact PNG/SVG bytes, and export as a modern Anki package with all 13 fixture cards. Separate native checks retain the original image and every mask for a partial occlusion group, restore all three exact images into a fresh store and reclaim them only after explicit purge. The first run rejected an assertion depending on unordered top-level deck query order; the corrected check compares full decks by ID while preserving exact child card ordering, then the whole 27-test suite was rerun on both emulators.

Native logs: 20261128-132657-531-phase6-recovery-hardening-accepted-api26.log and 20261128-132939-806-phase6-recovery-hardening-accepted-api37.log. Initial build/lint: 20261128-131757-517-recovery-interruption-media-build.log; final source/test lint: 20261128-133435-615-recovery-hardening-final-lint.log. Retained reports: artifacts/verification/phase6-recovery-hardening-accepted.

Visual review caught cramped checkbox-label spacing. The final layout adds 8 dp separation, centres the label and makes the entire labelled row at least 48 dp high. Two affected native flows pass again on each emulator, measuring the actual touch height, toggling the row and recreating/restoring successfully. A fresh API37 Sky/dark capture shows clear spacing and unclipped content/actions without a system error overlay. Build/lint: 20261128-133806-056-recovery-touch-target-build.log (0 errors, 10 warnings). Final APK focused logs: 20261128-134159-449-phase6-recovery-touch-target-api26.log and 20261128-134304-755-phase6-recovery-touch-target-api37.log. Evidence: artifacts/verification/phase6-recovery-touch-target. These focused checks supplement the preceding 27-per-device suite; they are not a full regression or minified-release claim.

General authoring undo and durable private journals remain unimplemented; EDITOR_DRAFT_PLAN.md records their source-conflict, verified patch, atomic storage, media-lease and save-acknowledgement contracts. BYOK, further accepted product work, broader accessibility/physical-device acceptance and the exact final minified artifact regression remain required. The public 1.3 APK is unchanged.


### Undo and private draft storage foundation — 2026-11-28

312 JVM tests pass, zero failures/errors/skips. Thirteen new tests cover exact undo/redo and redo branching; per-field/time-limited typing coalescing; cancellation of a typing group; clock rollback; malformed digests/spans/chains/versions; step/byte limits without losing current work; strict UTF-8 and complete surrogate boundaries; Unicode group metadata; serialization/reopen; and seeded edit sequences. EditorDraft/DraftFormat cover all four editor kinds, target/parent identity, frozen source-version metadata and bounded strict private decoding.

Eight new native DraftStore tests pass on each disposable API26/API37 emulator, zero failures/errors/skips, against the exact final debug APK. Actual on-disk reopen retains Unicode undo/redo and identity. Whole-file compare-and-set tokens reject stale/forked writes and late resurrection after discard, while identical retries are idempotent. Cancellation during a chunked platform AtomicFile write restores the acknowledged version; an unfinished platform AtomicFile state also reopens its committed version. Corrupt/unknown-version files are kept, explicit unreadable discard protects other records and refuses a repaired readable file, and count/32 MiB budget exhaustion does not evict existing work. Actual process-kill/editor UI recovery is not yet covered by these file-state simulations.

Build/test APK assembly and lint pass (0 errors, 10 existing warnings). Final build/lint: logs/phase-six/20261128-140701-944-draft-unicode-metadata-final.log. Native: 20261128-141038-066-phase6-draft-store-final-api26.log and 20261128-141129-996-phase6-draft-store-final-api37.log. Reports: artifacts/verification/phase6-draft-store-final. Initial engine evidence: 20261128-134744-643-text-journal-core.log; initial storage build: 20261128-135311-769-editor-draft-storage-build.log. The final run includes the later direct-patch and typing-group Unicode guards.

These are reusable core/storage foundations, not an implemented general editor feature. Notes/sheets, questions, cards and Q&A still need session/controller/form integration, resume/discard controls, source-conflict checks in Room, durable canonical-save acknowledgements, persistent image ownership and real lifecycle/process interruption coverage. Current editors still use their earlier saved-state forms. See EDITOR_DRAFT_PLAN.md; no user-visible undo/draft claim or full Phase Six completion is made. Ordinary study stays offline; no dependency, permission, backend, key service or public release was added.
