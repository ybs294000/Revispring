# Release gates

## Preserved 1.2 local candidate — historical evidence

- [x] Engine tests, repository integration and critical Compose flows pass.
- [x] Actual per-device JUnit counts checked: 62 engine tests, 69 each on API26/API37 (prior phase: 40 on API35); no skips.
- [x] Debug lint and release vital lint pass; one expected API33 attribute warning reviewed.
- [x] Release shrinking, APK and unsigned AAB builds succeed; test APK signature verified.
- [x] API26/API37 minified physical-tap, quiz/flashcard process-death and focus timer smoke tests pass.
- [x] Light/dark inspection in the original phase; 130% dark-mode API37 physical-input release smoke in phase two.
- [x] JSON/CSV round trips, database backup restore, invalid import rollback and historical snapshots tested.
- [x] Notification enabled/disabled/due-only behavior tested on Android; denied-permission/quiet-hours decisions tested independently.
- [x] Developer data isolated from release app; no credentials, signing keys, backend or network permission in source.

- [x] Room schema1→2 migration and actual install upgrade preserve old quiz history.
- [x] Full v3 restore with v1/v2 compatibility and ContentResolver JSON/CSV/Markdown operations tested.

- [x] Sky/Forest palettes, optional permission explanations and compact navigation; 200% visual issue fixed and rechecked.
- [x] Timer alarms, process-death recovery, denied permission/no replay and alert navigation verified; foreground-independent deadlines tested.

## User acceptance and publication — remaining

- [ ] Review on a physical phone, OEM battery policies, TalkBack, additional font sizes and tablet/landscape layouts.
- [ ] Exercise the system file picker with the intended storage providers and real study content.
- [ ] Final publication application ID and store assets; confirm Revispring name/trademark availability. The chosen display name and adaptive icon are implemented.
- [ ] User-owned upload key, secure storage and signed distribution bundle.
- [ ] Published privacy policy and applicable Play Console declarations/listing.
- [ ] Verify account-specific testing eligibility and complete applicable Play testing/review.
- [ ] User acceptance of grading, revision policy, notifications and visual design.
- [ ] Authorized upload to the chosen Play track.

Local build authorization does not publish the app or create/store a production signing key. Background study reminders are inexact. Timed focus/break alerts use precise alarms when permitted, with inexact/recovery fallbacks. Public availability depends on the remaining account/review steps.

## Expanded 1.3 candidate

- [x] Offline maths/images, bundles/Markdown imports and common Anki workflows implemented, with independent Anki verification.
- [x] Scoped recall/reminder inheritance and durable notification claims implemented and regression-tested.
- [x] Presets, bulk tools and verified optional automatic backups implemented; real local Android folder-provider restart/retention check passed.
- [x] Conservative coherent chunk/media cleanup and 10,000-card import/reopen/edit/backup benchmark passed on API26/API37.
- [x] Beta/free builds exclude Play SDK, Internet and billing permission; separately enabled paid adapter compiles. No live sale is claimed.
- [x] Full expanded test counts, debug lint and final release APK/AAB checks (180 engine/145 Android per device).
- [x] Exact development-signed minified APK, update/runtime/import/media/timer smoke, targeted visual review, checksum and anonymous GitHub download verification. See RELEASE_1_3.md.
- [ ] Owner phone/OEM/TalkBack/content-provider acceptance and publication steps above.
- [ ] Real Play license purchase/pending/ack/refund/restore tests before enabling sales; otherwise use the free fallback.
