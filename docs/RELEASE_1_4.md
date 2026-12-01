# Revispring 1.4.0 — final acceptance in progress

The signed APK is built and has passed upgrade checks; final Android17/full runtime acceptance is still running. Do not describe the entire release as accepted yet. Public1.3 files and receipts remain unchanged.

## Candidate artifact

- APK: `artifacts/candidates/1.4.0/Revispring-1.4.0.apk`
- Version1.4.0, versionCode14;6,556,091bytes (about6.6MB).
- SHA256: `7438b4a8b56f4af94230c4b3114e1e41dfef805a3ed09a23509143fea37b6a62`.
- Source1770a3c, branchphase-six; Room6, JSON6, binary bundle2.
- Native Kotlin/Compose/Material3; minSDK26,target37. Public-free/unlocked; Billing SDK and purchases disabled. Optional user-key Groq AI alone uses network.
- Minified/non-debuggable,16KiB aligned, development-signed for sideload testing. No development process harness or key-shaped credential literal is present. This is not a Play upload signing identity.
- Unsigned AAB, signature/permission reports and packaging receipt are beside the APK.

## Accepted evidence so far

382 engine cases pass,0failures/errors/skips. All353 native cases pass on Android8/API26,0failures/errors/skips; the API37 full run is running. The app JVM task has no test sources; it is not counted as extra passing tests. Debug lint passes with0errors,20warnings and1hint; release vital lint and minified APK/AAB assembly pass. Build log: logs/phase-six/release-1_4-public-free-package.log (7m4s). Artifact scan: artifacts/verification/release-1_4-artifact.json. Native evidence: artifacts/verification/release-1_4-clean-full.

Both emulators updated in place from the checksum-exact protected public1.3 APK, with no uninstall or data clearing. Actual SAF JSON exports before and after compare every legacy authored/history/schedule value and preference, allowing new defaulted fields. API26 preserved1subject/1quiz/12decks/2notes/11attempts/5sessions; API37 preserved1subject/1quiz/9decks/2notes/4attempts/17sessions. Evidence: artifacts/verification/release-1_4-upgrade.

Independent official Anki26.09.4 reimported the actual Android8 legacy/current/progress exports:8original GUID notes,13cards, exact fields/maths,2checksum-exact images and explicit progress/pause behavior. Evidence: artifacts/verification/release-1_4-native-anki/emulator-5554. Android17 and final minified compressed-Anki checks remain pending.

The prior exact debug checkpoint passed8actual AI process force-stops (preview/request/result/saved, two APIs), using a synthetic key and simulated transport with0provider calls. The final debug-byte repeat is pending. Earlier real synthetic Groq note/quiz acceptance is separately recorded in VERIFICATION.md; the exposed chat key is not reused.

## Scope and architecture

All accepted capability areas are implemented; see [ACCEPTANCE_1_4.md](ACCEPTANCE_1_4.md) for the complete feature matrix and [ARCHITECTURE.md](ARCHITECTURE.md) for decisions. The JVM-only engine owns grading, schedules, analytics, exam planning, portable definitions and recovery/version rules. Android repositories own atomic Room operations, immutable private assets, durable journals/receipts and Keystore credentials. Feature UI uses Compose/ViewModels/Flow; worker/alarm/media/widget adapters remain separate. No backend, account requirement, advertisements, tracking or developer-funded AI service is introduced.

## Open final gates

- API37 full regression, final debug process repeat and independent export verification.
- Exact minified APK physical-input offline quiz/card/focus/file-picker/interruption/notification checks.
- Exact minified audio/background-playlist/PDF persistence checks, compressed Anki import/export with independent verification and focused visuals.
- Final source/documentation review and APK/phone-checklist handoff.

Earlier failed runs remain in VERIFICATION.md and their original XML/log directories; they are not counted as passing full runs.

## Owner handoff

Use [PHONE_TEST_1_4.md](PHONE_TEST_1_4.md) after final acceptance. Physical-phone audibility/microphone quality, headset/OEM behavior, TalkBack and intended personal content/providers still need owner acceptance. Play publication additionally needs owner account/signing/listing/privacy and applicable testing/review steps. Real purchases stay disabled until actual Play license tests pass. Supported imports are bounded; arbitrary Anki scripts/add-ons, OCR/transcription and unrestricted document formats are not promised.
