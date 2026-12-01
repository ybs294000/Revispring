# Trash and content recovery

Use Organize > Move to Trash or a content delete control. Settings > Trash & recovery lists saved deletions, restore actions and explicit permanent removal. Subject deletion captures current children; chapter deletion detaches surviving content. Historical attempts and review evidence remain independent and are never regraded.

Trash holds up to 100 snapshots without automatic expiry. Deletion validates the portable-data byte budget before committing. Bulk deletion is atomic: insufficient capacity deletes nothing. Permanent removal skips recovery after explicit confirmation. Purge removes a snapshot; older backups/history may retain content, and binary files are not necessarily removed immediately.

## Restore safeguards

Restore never overwrites conflicting live IDs or a newer native group source. Existing parent names/settings stay intact. Restore a parent still in Trash first. Permanently missing parents/audio dependencies require an explicit recreation choice. Recreated audio dependencies retain the original file reference while omitting private bookmarks/listening notes.

Chapter reattachment and playlist membership use fingerprints, preserve later edits and report skipped memberships. Native groups preserve source/provenance, variant order, audio cues and schedules. Restoring content does not start audio playback.

Content/schedule changes and bounded replay receipts commit in one Room transaction. Current owners observe committed completion across recreation rather than receiving callbacks into destroyed screens. Bulk actions block duplicate submission and follow committed collection state. Restore/purge receipts retain up to 1,000 insertion-ordered operations.

## Media, backups and drafts

Full JSON/ZIP backups include recovery payloads; selected sharing excludes Trash and technical receipts. Historical images, original Anki archives and occlusion masks remain reachable while recoverable. Cleanup checks live/history/Trash/private-draft references. JSON alone does not transport binary originals.

Durable raw editor journals and undo/redo are separate from Trash. They retain verifiable text patches and private media ownership; successful publication uses transactional acknowledgement. See [editor recovery](EDITOR_DRAFT_PLAN.md) and [source-copy safety](CONTENT_DUPLICATION.md).

Verification covers all 13 catalog kinds, database reopen/replay, injected write rollback, bulk-budget rollback,10,000-card restore, exact schedules, missing parents, recreation, source provenance and media reachability. Actual results and final artifact boundaries are in [verification](VERIFICATION.md).
