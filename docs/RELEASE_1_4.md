# Revispring 1.4.0

Native Android study workspace. Final device acceptance is in progress; the artifact below is built and statically verified. Completed earlier checkpoints are listed separately from checks on these exact bytes.

## Artifact identity

| Property | Value |
| --- | --- |
| APK | `artifacts/candidates/1.4.0/Revispring-1.4.0.apk` |
| Version / code | 1.4.0 / 14 |
| Size | 6,556,091 bytes |
| SHA-256 | `5716067cf437fea49238117f77c51ecadff3ff301dc33ed52e0adf52e184ae93` |
| Build source | `1c8e3ec99650c1afdd53dd8bac190e7d4e6b1a37` |
| Android | Minimum26, target37 |
| Data versions | Room6, JSON6, media bundle2 |
| Signing | Local development identity for sideload testing |

The package is minified, non-debuggable and16KiB aligned. Signature, packaged-credential-format and development-harness checks pass. All study features are unlocked. Optional personal-key AI uses network; ordinary study is offline. The unsigned AAB and packaging/signature reports accompany the APK. This development signature is distinct from an owner-controlled Play signing identity.

## Build verification

Engine **382 cases pass**, with no failures/errors/skips. Debug lint, release vital lint, debug assembly, minified release assembly and unsigned bundle generation pass in the isolated serialized run:

`logs/phase-six/20261201-104955-190-final-isolated-serialized-package.log`

Static APK evidence: `artifacts/verification/final-1_4-artifact.json`. Packaging identity: `artifacts/candidates/1.4.0/receipt.json`. The app JVM task has no test sources and is not counted as extra passing tests.

## Android verification

API37 has passing evidence for all **354 distinct native cases** on identical application bytes:351 pass in the complete run, and the remaining3 pass in a clean targeted rerun after test-helper synchronization repairs. The original failing report is retained. This is complete case coverage across the full run and explicit repairs, not a claim that one monolithic run passed354/354. The strict evidence gate checks case identities, installed APK hashes and the limited test-only source changes.

The production navigation-bar contrast correction passes an actual dark/light/dark rendered-pixel test on API26. All six assessment-authoring tests and the image-study flow pass there. Final API26 regression and exact signed-APK runtime acceptance remain in progress. See [verification](VERIFICATION.md) for evidence boundaries.

A previous full API37 run was blocked by an Android System UI ANR. Its interrupted225-case report and diagnostic screenshot are preserved under `artifacts/verification/final-full-354/systemui-interrupted` and the adjacent evidence directory. It is not accepted as a successful full run. The recovered device passed preflight and the targeted12 cases before the new full run.

Earlier checkpoints separately establish protected1.3-to1.4 in-place updates on both APIs, independent official Anki reimport, actual quiz/card process recovery, background audio controls and PDF annotation/page/bookmark persistence. These are supporting evidence, not substitutes for final-byte acceptance. See [verification](VERIFICATION.md).

## Implemented scope

See [the acceptance matrix](ACCEPTANCE_1_4.md) for all capability areas and [architecture](ARCHITECTURE.md) for boundaries. Grading, schedules, analytics, exam planning and portable-data rules live in the JVM-only engine. Android repositories own atomic Room operations, immutable private media, durable journals and Keystore credentials. Compose/ViewModels/Flow provide the feature UI; worker/alarm/media/widget adapters remain separate.

## Device handoff

The [phone checklist](PHONE_TEST_1_4.md) covers installation/update, hardware audio, microphone/headset routing, OEM notification timing, TalkBack and personal imports. Emulator evidence cannot establish these properties. Play publication additionally requires owner account/signing, listing/privacy declarations and applicable testing/review. Supported import formats have explicit bounds; arbitrary Anki scripts/add-ons, OCR, transcription and unrestricted document editing are outside the implementation.

Published1.2/1.3 artifacts and receipts remain unchanged.
