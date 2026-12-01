# Release gates

Current package identity and evidence are recorded in [Revispring 1.4](RELEASE_1_4.md) and [verification](VERIFICATION.md). Checkmarks describe completed checks, not guarantees of defect-free behavior.

## Version 1.4 package

- [x] All accepted capability areas have implementation and test boundaries in [the feature matrix](ACCEPTANCE_1_4.md) and [source coverage map](TEST_COVERAGE.md).
- [x] 382 engine tests, debug lint, release vital lint, debug/release APK assembly and bundle generation pass.
- [x] Signed, minified APK identity, development-harness exclusion, credential-pattern scan and 16 KiB alignment checks pass.
- [x] API 37 has passing evidence for all 354 distinct native cases, using an intact full report and three explicit passing repairs on identical app bytes.
- [x] API 26 full native regression passes all 354 cases with zero failures/errors/skips.
- [x] Exact APK passes modern Anki import/export with independent official Anki and Markdown/image-bundle import on API 37.
- [x] Exact APK passes saved-playlist background playback, system Pause, microphone-service recording and PDF page/bookmark/annotation recovery on API 37.
- [x] Exact-artifact quiz, card, focus, file-provider and advanced assessment/exam flows accepted on API 26/37; real timer delivery/denial/no replay passes on API 37, with native alarm/worker coverage on API 26.
- [x] Focused light/dark/enlarged-text review, authentic screenshots, release documents and anonymous GitHub download checksum verification completed.
- [x] Root MIT license and third-party notices retained; credentials, signing keys, personal data and generated builds excluded from Git.

## Physical-device acceptance

Use [the phone checklist](PHONE_TEST_1_4.md) for installation/update, personal files, actual microphone audibility, headset routing, OEM background behavior, launcher widgets and TalkBack. Emulator tests do not establish these hardware/provider properties.

## Google Play publication

Owner-controlled account setup, upload/signing identity, listing and support details, accurate store screenshots, privacy/Data safety declarations, account-specific testing eligibility and review remain publication gates. A sideload package does not establish Play approval. See [publication setup](PLAY_ACCOUNT_SETUP.md).

## Preserved baselines

Published 1.2 and 1.3 files and receipts remain unchanged. Their historical counts and permissions are documented separately in [the 1.2 report](PHASE_THREE_DELIVERY.md) and [the 1.3 report](RELEASE_1_3.md).
