# Revispring 1.4.0

Native Android study workspace with completed logical, native and signed-APK functional acceptance. The development-signed package is intended for sideload installation and [phone acceptance](PHONE_TEST_1_4.md).

[Download APK and checksums](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.4.0). The public APK was downloaded anonymously and its 6,556,091 bytes match the SHA-256 below.

## Package identity

| Property | Value |
| --- | --- |
| APK | `Revispring-1.4.0.apk` |
| Version / code | 1.4.0 / 14 |
| Bytes | 6,556,091 |
| SHA-256 | `5716067cf437fea49238117f77c51ecadff3ff301dc33ed52e0adf52e184ae93` |
| Build source | `1c8e3ec99650c1afdd53dd8bac190e7d4e6b1a37` |
| Android | Minimum API 26, target API 37 |
| Data | Room 6, JSON 6, media ZIP 2 |
| Signing | Development identity; separate from owner-controlled Play signing |

The APK is minified, non-debuggable and 16 KiB aligned. Signature, packaged-credential-pattern and development-harness exclusion checks pass. Ordinary study is offline; optional personal-key AI alone uses app network access. Project and third-party license texts accompany the package.

## Verified behavior

- **382 engine cases pass**, with no failures/errors/skips. Debug lint, release vital lint, debug/release APK assembly and unsigned bundle generation pass.
- **API 26: 354 cases pass in one complete native run**, with no failures/errors/skips.
- **API 37: all 354 distinct native cases have passing evidence**: 351 in the intact full report and three in a clean targeted rerun after test-helper synchronization repairs. Identical application bytes and strict case identity/source checks are required. This is not a single 354/0 invocation.
- The exact signed APK passes real-picker compressed Anki import/export with independent official Anki, Markdown/images, saved-playlist background controls, microphone-service recording, PDF recovery, quiz/card/focus recovery and v6 provider export/restore on both APIs.
- All eight quiz flows pass, with seven objective answers correct, descriptive self-assessment saved after restart and the original completion snapshot unchanged. Android 8 additionally exercises actual ordering move controls.
- Saved exams/syllabi produce reviewed 120-minute plans and no duplicate proposals after restart on both APIs. Probe synchronization/ownership repairs and resumed evidence remain explicit in [verification](VERIFICATION.md).
- API 37 passes actual one-minute background timer delivery, tap destination, permission denial and no replay. API 26 passes native alarm/worker coverage; the external notification-shell probe requires API 33+.
- **Eight actual AI process stops pass**, four scenarios on each API, using synthetic transport. Separately recorded real synthetic Groq checks remain distinct from current recovery checks.

The [feature matrix](ACCEPTANCE_1_4.md) and [source/test map](TEST_COVERAGE.md) identify implemented capability boundaries. Exact receipts, original failures and logs remain in ignored local verification artifacts; the downloadable verification summary records accepted gates. The unsigned AAB remains a development artifact, not a store upload.

## Device and publication boundaries

[Authentic screenshots](screenshots/1.4/README.md) document focused visual review. Physical audibility, microphone/headset routing, OEM notification timing, TalkBack and personal content/provider compatibility require the [phone checklist](PHONE_TEST_1_4.md). Play account/signing, listing/privacy declarations and applicable testing/review remain owner-controlled publication gates.

Published 1.2 and 1.3 artifacts and receipts remain unchanged. Arbitrary Anki add-ons/scripts, full Notion databases/Obsidian plugins, OCR, transcription, cloud synchronization and unrestricted document editing are outside the supported implementation.
