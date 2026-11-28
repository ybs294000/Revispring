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

Background playback deletion reconciliation is now verified separately below. Explicit missing-parent and active-operation interruption UI paths need broader native coverage. Original Anki archive and raw-mask cleanup retention should receive dedicated native regressions, beyond the current engine reachability checks and note-image backup test. Legacy delete callbacks will be moved to the same durable current-owner completion pattern as the new Organize recovery dialog. General authoring undo and durable private draft journals remain separate unfinished work. Physical-device/TalkBack/tablet/OEM acceptance and the final exact minified signed APK regression remain required. This checkpoint introduces no backend, network permission or AI service.


### Audio deletion integration — 2026-11-28

The background Media3 service now reconciles deleted library sources and cues from Room invalidation, rechecks current storage before acting on delayed snapshots, and avoids applying a stale reconciliation after a newer queue change. Deleting the active source pauses the remaining queue; deleting a queued source preserves current playback. Empty queues clear the durable transport checkpoint. Restoration does not initiate playback. Historical saved audio excerpts remain resolvable through their retained evidence.

299 JVM tests remain passing; debug/test APK assembly and lint pass (0 errors, 10 warnings). 18 focused Android tests pass on each API26/API37 emulator, zero failures/errors/skips. The suite includes real local ExoPlayer background playback, current/queued deletion, subject deletion, checkpoint reconciliation, restoration without autoplay, historical clipped audio, and repeated recovery/storage regressions. It supplements the earlier 26-per-device recovery/UI checkpoint; these overlapping suites are not a full-device regression or physical audibility test. Build: 20261128-130422-029-recovery-audio-build.log. Native: 20261128-130713-851-phase6-recovery-audio-api26.log and 20261128-130924-817-phase6-recovery-audio-api37.log. Retained reports: artifacts/verification/phase6-recovery-audio.

Further recovery interruption/media/provenance acceptance, legacy callback hardening, authoring undo/private draft journals, BYOK, remaining accepted product work and exact final minified release acceptance remain required. Public 1.3 remains unchanged.
