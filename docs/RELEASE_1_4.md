# Revispring 1.4.0 — release acceptance in progress

Final minified/signature/installed-byte acceptance is still open. Do not distribute this report as a completed stable release yet. The preserved public1.3 download is unchanged.

Implemented scope is mapped in [ACCEPTANCE_1_4.md](ACCEPTANCE_1_4.md). Owner phone checks are in [PHONE_TEST_1_4.md](PHONE_TEST_1_4.md).

## Current protected checkpoint

Sourcefe1637d; development versionCode14; Room6. Private debug APK: `artifacts/checkpoints/phase6-release-safety/Revispring-1.4-release-safety-debug.apk`,26,310,763bytes, SHA256 `fb71c4243ebaf49993333dbb0b88f6117d71f270d46acc5b13daeb4889466ef6`. Separate debug package; not the final phone update APK.

381 JVM engine tests pass. Eight assessment/input UI tests per API26/API37 pass, and eight actual AI process force-stops pass on those exact installed bytes. The broader353-per-device suite is running. Earlier targeted31-case API26 acceptance had28 successes and3 failures; the three repaired assessment/input tests subsequently passed. Old failures remain in their original evidence directories.

## Final gates still open at this entry

- Complete all-native regression, resolving failures and retaining exact-artifact evidence.
- Final lint, minified APK/AAB, signing,16KiB alignment, permission/development-harness/credential scan.
- Actual1.3→1.4 install upgrade, full legacy data preservation, runtime offline study/interruption/file-picker smoke.
- Exact minified modern compressed Anki import/export and independent Anki verification.
- Focused final visual review and final APK/checksum handoff.

The intended phone build is public-free/unlocked with purchases disabled and no Billing SDK. Optional user-key AI alone uses network; study works offline. A development-signed sideload APK is not a Play production upload identity. Real Play purchases are deliberately not enabled before owner configuration/license acceptance. No publication, owner-phone/TalkBack/OEM/microphone quality or store approval is claimed.
