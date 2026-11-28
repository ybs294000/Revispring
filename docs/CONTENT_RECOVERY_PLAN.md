# Content recovery — design and remaining work

Payload trash and restoration now have a verified private phase-six checkpoint; see CONTENT_RECOVERY.md. Further interruption/media/audio integration and final release acceptance remain required. Editing undo and durable draft journals remain unimplemented. Independent content duplication is verified separately; see CONTENT_DUPLICATION.md. Do not treat the in-progress recovery build as a verified release.

## Invariants

- A delete and its recoverable snapshot must commit together. Validation/storage failure leaves the original content present.
- Keep IDs, original Anki provenance, recall policies, schedules and binary references. Attempts, learning events and review logs stay immutable and need not be copied into every tombstone.
- Restore atomically. Reject conflicting live root/item IDs rather than replacing current work. Required existing parents may keep their current names; missing parents need a deliberate recovery path.
- History, trash, live editors and import/print leases all contribute to image/archive/attachment reachability. Storage cleanup must not reclaim recoverable bytes.
- Full backups include recovery records and their binaries. Selected sharing excludes trash, private drafts and personal shortcuts by default.
- Use bounded non-recursive snapshot models. Do not nest an arbitrary StudyPack string inside workspace trash: that risks recursive validation, escaped size amplification and accidental private-history duplication.
- Keep explicit item/byte budgets and meaningful error messages. A full recovery budget must not silently trigger permanent deletion or destructive retention.

## Deletion boundaries to integrate

StudyRepository owns subject, chapter and quiz deletion. ContentRepository owns deck/note/Q&A deletion and card edits. FeatureSettingsRepository.bulk currently performs direct collection deletes and needs the same snapshot boundary. Workspace audio/document/exam/playlist deletion paths need equivalent coverage when exposed.

Deleting a subject cascades its current content and current schedules, while historical evidence remains. A chapter deletion currently detaches surviving content. Chapter recovery must compare captured post-delete location/definition versions before reattaching; later user edits/moves take precedence and skipped reattachments must be reported. It must not restore old copies over newer edited notes or decks.

Question/card/prompt recovery requires parent IDs, original position and stale-safe parent/group checks. Native card groups need source-version consistency; restoring an old cloze/occlusion variant must not rewind a newly edited group. Retain original masks and audio excerpts in reachability.

Existing source archives can stay in the top-level archive store with reachability from trash, avoiding duplicating a large Anki archive per deleted deck. Retained binary descriptors must validate every restored cue/document and fresh ZIP backup must restore the original bytes.

## Drafts and editing undo

Use a private versioned atomic journal addressed by a small saved-state ID, with bounded source content and bounded undo history. Never serialize a large note/quiz/deck or thousands of pointers into Android's Binder state. Preserve current drafts across asynchronous media imports; flush on lifecycle boundaries and record source versions so stale drafts cannot overwrite newer content. Discard/save must release only that draft's leases. Restored drafts and generated AI suggestions require explicit review.

## Required evidence

Engine checks: bounded capture/restore, ID collisions, moved/renamed parents, changed native groups, schedule preservation, immutable history, full-backup round trips, sharing exclusions, size limits and idempotency.

Native checks: transaction rollback on capture/restore failure, bulk deletion, real DB reopen, concurrent edits, storage cleanup and fresh image/audio/PDF/Anki bundle restoration. UI checks: delete-to-trash/restore/permanent-delete confirmation, recreation, accessible recovery summaries and draft/undo continuity. Test only disposable debug packages. Exact final minified release acceptance still applies.

## Implementation checkpoint, 2026-11-28

`RecoverySnapshots` captures all 13 catalog kinds as non-recursive typed definitions. `RecoveryEngine` deletes, restores and purges with bounded durable operation receipts. Trash is capped at 100 snapshots and operations at 1,000 receipts; deletion also checks the portable JSON byte budget. It never expires content automatically. Existing identities are not overwritten, missing parents in Trash must be restored first, and permanently missing parents require explicit permission. Unit reattachment guards authored definitions while preserving current playback/page/completion progress. Audio playlist restoration skips subsequently edited playlists. Historical records remain outside the deletion payload.

The Room adapter applies validated definition/schedule/policy differences and workspace changes inside one transaction. Legacy subject/chapter/collection deletion and bulk deletion use this boundary; explicit child deletion and Organize controls are being integrated. Original Anki archives and image-occlusion masks referenced by Trash participate in cleanup/backup reachability. Full backups carry Trash; selected sharing uses an explicit fresh workspace and excludes it.

Engine evidence: 298 JVM tests pass (`20261128-124102-136-recovery-engine-transitions-fixed.log`), including eight snapshot tests and eight transition tests. These cover all content kinds, stale requests, replay, conflicting IDs, parent dependencies, changed native groups, chapter guards, playlist edits and the snapshot-count limit. First Android debug/instrumentation assembly succeeds (`20261128-124300-243-recovery-room-build.log`); this is compilation evidence only. Native acceptance and UI checks are pending and will be recorded after execution.
