# Verification

Verification identifies the tested source, package bytes, device and actual result files. A passing earlier package does not establish acceptance of a later one. The current package is described in [the release report](RELEASE_1_4.md); implementation boundaries are mapped in [test coverage](TEST_COVERAGE.md).

## Version 1.4 artifacts

| Artifact | SHA-256 |
| --- | --- |
| Signed minified APK, 6,556,091 bytes | `5716067cf437fea49238117f77c51ecadff3ff301dc33ed52e0adf52e184ae93` |
| Debug APK used for final native/process checks | `41654ceffcd9116fcd478b056f2c04ac11b12337d318e0644fe07e2a23c25112` |

Production build source: `1c8e3ec99650c1afdd53dd8bac190e7d4e6b1a37`. Subsequent changes concern test helpers, serialized build scheduling, verification scripts and documentation. No production feature change is inferred from a documentation commit.

## Automated gates

| Layer | Result | Evidence under ignored local artifacts/logs |
| --- | --- | --- |
| JVM engine | 382 cases pass; no failures, errors or skips | Engine JUnit XML and `20261201-104955-190-final-isolated-serialized-package.log` |
| Build | Debug lint, release vital lint, debug/release assembly and unsigned bundle generation pass | Same isolated serialized build log |
| APK inspection | Signature, non-debuggable state, development-harness exclusion, credential-pattern scan and 16 KiB alignment pass | `final-1_4-artifact.json` and candidate signature/permissions reports |
| API 37 native | All 354 distinct cases have passing evidence; details below | `final-native-api37-regression.json` |
| API 26 native | 354 cases pass in one full run; zero failures, errors or skips | `final-full-354/api26` |
| Evidence verifier | 3 adversarial Python tests pass | `scripts/tests/test_verify_native_repair.py` |

The app JVM task has no test sources and is not counted as extra passing tests. Local checks are not represented as a remote CI run.

### API 37 case accounting

The intact complete report contains **351 passes and 3 test-helper failures**. A clean three-case rerun passes exam authoring, returning from Android printing and real microphone-service recording after synchronization repairs. Data assertions remain intact; the recording still requires valid bytes and at least 500 ms encoded duration. This is complete 354-case coverage across the full run and explicit repairs, **not a single 354/0 invocation**.

The strict verifier checks unique class/method identities, exact full/rerun counts, absence of errors/skips, actual installed/host APK equality and source differences limited to those three reviewed test helpers. It rejects missing, duplicate, unrelated or still-failing repairs. Original full failures remain in `final-full-354/api37-current-node/native`; clean repairs remain in `final-three-native-repairs/api37/native`.

The API 26 run completes in 13 minutes 19 seconds (`20261201-205449-449-final-full354-api26.log`). Its installed debug APK identity was measured during active instrumentation and matches the hash above (`final-full-354/api26-current-identity/application-identity.json`).

## Exact minified APK acceptance

| Flow | API 37 | API 26 |
| --- | --- | --- |
| Current compressed Anki import through system picker | Pass | Pass |
| Android Anki export, independent official Anki reimport, original GUID and exact image | Pass | Pass |
| Markdown/image ZIP preview, import and note opening | Pass | Pass |
| Saved audio playlist after Home, system Pause and real microphone-service recording | Pass | Pass |
| Rendered PDF page, saved bookmark and exact annotation after process restart | Pass | Pass |
| Three original quiz types at full marks, answer recovery, flashcard authoring/rating and focus-session recovery | Pass | Pass |
| Real Downloads-provider v6 JSON export and identical restore | Pass | Pass |
| Actual one-minute timer after background process removal, tap destination, permission denial and no replay | Pass | Native alarm/worker checks pass; external shell probe requires API 33+ |
| All eight question types, seven objective answers, appended self-assessment and unchanged original result | Pass | Pass |
| Saved exam/syllabus, reviewed 120-minute plan and no duplicate tasks after restart | Pass | Pass |

Evidence: `final-minified`, `final-media`, `final-runtime` and `final-eight-types`, with per-device receipts and dedicated logs. Import probes run in the serialized installation/export chain; independently hashed installed APK receipts establish package identity. Native compression/R8 behavior is exercised on the signed release, not inferred from debug tests.

## Recovery and optional AI

The final debug APK passes **8 actual AI process stops across API 26 and API 37**, covering four scenarios on each device: preview, request, result and saved. Distinct restarts exercise Keystore reopening and durable work without automatic resend. This transport is synthetic, with no provider calls. Evidence: `final-ai-process-api26/verification.json` and `final-ai-process-api37/verification.json`. Both identify the exact debug APK above.

Separate real synthetic provider checks pass host note generation and Android quiz generation through the compiled Groq transport, Android TLS, Keystore reopen, selected-only context, validation, explicit save and Room acknowledgement. Evidence: `live-groq-typed/api26.json` and `live-groq-typed-api37/api37.json`. No credential or personal study content is retained in these fixtures. Provider availability, account limits and factual output quality are not guaranteed by those requests.

## Supporting and rejected evidence

Earlier protected 1.3-to-1.4 in-place upgrade checks preserve legacy values/preferences on both APIs (`release-1_4-upgrade`). Independent official Anki reimports of legacy/current/progress exports preserve 8 original GUID notes, 13 cards, maths, two exact images and explicit pause/progress behavior (`release-1_4-native-anki`). These supporting checkpoints remain distinct from final-byte runtime receipts.

Original failing/interrupted runs are retained and excluded from passing totals. Exact-APK probe repairs include bounded fresh accessibility trees, actual dialog scroll bounds, explicit ordering moves, stable enabled touch targets and title-owned exam actions. API 26 exam acceptance resumes the saved-plan deduplication step after an unregistered Generate touch; the initial 120-minute proposal, exact exam title, actual restarts and final zero-task hierarchy are retained separately. These are not described as one uninterrupted green invocation. They include a pre-existing System UI ANR, asynchronous UI-helper failures and a parallel Kotlin FIR lint failure. Device preflight rejects blocking OS dialogs; serialized Gradle defaults match the passing packaging invocation. Retained evidence includes `final-full-354/systemui-interrupted`, `api37-first-complete`, `api37-repaired`, targeted repair directories and dedicated logs. No JUnit report is rewritten into a green result.

Published [1.3](RELEASE_1_3.md) and [1.2](PHASE_THREE_DELIVERY.md) artifacts remain unchanged. Their historical counts do not describe 1.4.

## Visual and phone boundaries

[Authentic screenshots](screenshots/1.4/README.md) identify the package, API, appearance and font scale. Theme/system-bar pixel checks, tablet layout and enlarged-text native tests supplement focused visual inspection.

Physical audibility, microphone quality, headset routes, OEM timing, personal-content/provider compatibility and TalkBack require [phone acceptance](PHONE_TEST_1_4.md). Play account, signing, listing/declarations and store testing/review remain separate owner-controlled publication gates.

## Distribution

[The 1.4.0 release](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.4.0) includes the APK, checksum, notices archive and 24-gate verification summary. An anonymous canonical-URL download matches all 6,556,091 APK bytes and the pinned SHA-256 (`final-public-download.json`). Public documentation commit: `7cfa9b80127a947227944ceb6aad0d2ddccab291`. Earlier published releases remain unchanged.

## Reproduction

Use the pinned wrapper/toolchain and `scripts/run_checks.ps1`. `scripts/verify_final_1_4.py` validates the collected version-specific receipts and writes the public gate summary; it does not execute tests. `verify_test_results.py` rejects empty, failing, skipped or insufficient suites; `verify_native_repair.py` validates explicit repaired-case accounting. Run instrumentation only on verified disposable emulators, serialize Gradle and per-device UI work, and keep generated evidence, credentials, local SDK configuration and signing material outside Git.
