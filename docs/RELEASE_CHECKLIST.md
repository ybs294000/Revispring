# Release gates

## Local candidate — completed

- [x] Engine tests, repository integration and critical Compose flows pass.
- [x] Actual per-device JUnit counts checked: 27 engine tests, 16 on API26, 16 on API35; no skips.
- [x] Debug lint and release vital lint pass; one expected API33 attribute warning reviewed.
- [x] Release shrinking, APK and unsigned AAB builds succeed; test APK signature verified.
- [x] API26/API35 physical-tap and process-death resume smoke tests pass.
- [x] Light/dark visual inspection and 130% text-size release smoke.
- [x] JSON/CSV round trips, database backup restore, invalid import rollback and historical snapshots tested.
- [x] Notification enabled/disabled/due-only behavior tested on Android; denied-permission/quiet-hours decisions tested independently.
- [x] Developer data isolated from release app; no credentials, signing keys, backend or network permission in source.

## User acceptance and publication — remaining

- [ ] Review on a physical phone, API37, OEM battery policies, TalkBack, large fonts and tablet/landscape layouts.
- [ ] Exercise the system file picker with the intended storage providers and real study content.
- [ ] Final application ID, name, branding and store assets.
- [ ] User-owned upload key, secure storage and signed distribution bundle.
- [ ] Published privacy policy and applicable Play Console declarations/listing.
- [ ] Verify account-specific testing eligibility and complete applicable Play testing/review.
- [ ] User acceptance of grading, revision policy, notifications and visual design.
- [ ] Authorized upload to the chosen Play track.

Local build authorization does not publish the app or create/store a production signing key. Background notifications are inexact. Public availability depends on the remaining account/review steps.
