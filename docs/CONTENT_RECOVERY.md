# Content recovery

Private Phase Six development checkpoint, 2026-11-28. The public 1.3 release is unchanged. This does not complete all of Phase Six.

## Behavior

Use Organize > Move to Trash for any catalog content kind, or the existing subject/chapter/quiz/collection/item delete controls. Settings > Trash & recovery lists saved deletions, restoration and explicit permanent-removal confirmation. Subject deletion captures current child content; chapter deletion detaches surviving content. Native card variants retain source/provenance, original order, audio cues and schedules. Attempts and other historical evidence remain outside deletion payloads and are never regraded.

Trash stores at most 100 snapshots and has no automatic expiry. Deletion checks the portable JSON byte budget before committing; a full budget rejects the operation without deleting content. Bulk deletion is atomic: exceeding remaining capacity deletes nothing. Purge removes the snapshot; history and older exported backups may still contain the content. Binary attachment descriptors are conservatively retained; purge does not promise immediate removal of every audio/PDF file.

Restore never overwrites conflicting live IDs or a newer native group source. Existing parent names/settings are retained. Parents still in Trash must be restored first. Recreating permanently missing parents/audio dependencies requires the explicit checkbox; recreated audio dependencies retain the original file reference but omit bookmarks/listening notes. Chapter reattachment and audio playlist membership use fingerprints, preserve newer edits and report skipped memberships. Current audio position, PDF page and exam completion are preserved when reattaching chapters.

Full JSON/ZIP backups include recovery payloads; selected sharing excludes Trash and technical recovery receipts. Recoverable Markdown images, original Anki archives and native occlusion masks stay reachable for cleanup/export. Restore/purge receipts are bounded to 1,000 insertion-ordered operations and permit replay after database reopen. Content and schedule changes share the same Room transaction as the receipt.

## Evidence

299 JVM tests pass. Snapshot and transition checks cover all 13 catalog kinds, stale requests, conflicting identities, current parent names/locations, missing-parent dependencies, native group conflicts, chapter membership guards, edited playlists, count limits, full portability and private-sharing exclusions.

26 focused Android tests pass on each named disposable API26/API37 emulator, with zero failures/errors/skips. These include the new recovery tests plus duplication, knowledge UI, storage cleanup and workspace regressions. Evidence includes actual file database close/reopen and replay; an injected SQLite workspace-write failure rolling back definitions/schedules/receipt; bulk capacity rollback; 10,000-card chunked delete/restore; exact schedule values; image retention through soft deletion and a fresh ZIP; image reclamation after purge; and restore/permanent-removal controls across real activity recreation. Unrelated notes remain intact.

Build/lint: logs/phase-six/20261128-125124-003-recovery-acceptance-build.log. Native: 20261128-125713-070-phase6-recovery-accepted-api26.log and 20261128-125922-969-phase6-recovery-accepted-api37.log. Retained XML and raw visuals: artifacts/verification/phase6-recovery-accepted. Two API37 Sky/dark captures were inspected: restore dialog and empty result, legible without clipped controls or system error overlays. Final test-source lint is recorded separately in VERIFICATION.md.

The first native run was rejected: assertions wrongly depended on unordered SQL row positions and assumed a one-note UI fixture. Tests were corrected to compare IDs and exact schedule values and preserve the unrelated reference note, then the complete focused suite was rerun on both emulators. No failures were hidden or counted as passes.

## Remaining acceptance

Background playback, explicit missing-parent choices, active-operation recreation, original Anki provenance and raw-mask retention now have native coverage; see the later verification records below. Source delete dialogs use persisted completion, and bulk move/delete follows committed database state. General authoring undo and durable private draft journals remain separate unfinished work. Physical-device/TalkBack/tablet/OEM acceptance and the final exact minified signed APK regression remain required. This checkpoint introduces no backend, network permission or AI service.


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
