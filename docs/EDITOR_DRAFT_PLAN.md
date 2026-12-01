# Durable authoring journals and undo

Notes, revision sheets, Q&A, questions and cards use private journals with undo/redo, keep/resume/discard and guarded canonical save. Large raw forms remain outside Android saved-state Bundles. [Release verification](RELEASE_1_4.md) distinguishes native storage/lifecycle checks from actual process-stop evidence.

## Engine contract

Use versioned, non-recursive editor records with an editor kind, target/parent IDs, immutable original source hash (or absence for new content), revision, current bounded JSON form state and verified undo/redo text patches. Screen-specific form codecs preserve incomplete fields without treating them as valid canonical definitions. Never store an arbitrary StudyPack/workspace or credentials in a draft.

Patches store a UTF-16 offset, removed/inserted strings and before/after digests. Longest-prefix/suffix boundaries must never split surrogate pairs; strict UTF-8 round-trip validation prevents silently replacing isolated surrogates. Undo/redo checks the current digest and exact replaced span before applying. New edits clear redo. Coalesce typing only within the same field and a short monotonic non-negative time window; field changes, attachments and explicit actions start a new step. Bound steps and patch bytes; drop only the oldest undo steps when necessary, never silently discard current authored text.

Implemented core/store budgets: 2 MiB current text, 2 MiB undo/redo patches, 100 steps, 20 drafts and 32 MiB total published private storage. A serialized file is capped at 16 MiB. Screen-specific maximum forms and repair paths have separate native regression coverage. Budgets are explicit errors, not permission to evict another draft. Oversized persistence failures leave the editor buffer available and visibly unsaved. Keep the pure engine independently tested with Unicode, malformed patches, redo branches, coalescing boundaries, clock rollback and size limits.

## Native storage and lifecycle

Use an AtomicFile journal under Android noBackupFilesDir, with bounded strict decoding and explicit version/integrity checks. File names derive from validated small IDs/hashes inside that directory. Retain unreadable files for explicit recovery instead of returning an empty successful draft. Store only IDs, preview flags and small controls in Android saved state; large form state stays in the retained ViewModel session and journal. On reopening, load the journal before enabling editing so a late disk read cannot replace new typing.

Update the in-memory form immediately; persist ordered revisions on IO. Serialize writers and reject stale revisions. Expose the acknowledged disk revision, persistence failures and a flush boundary; do not label pending writes as saved. Flush on lifecycle transitions. Verify actual file close/reopen and process-death recovery, not only activity recreation.

Compare the original source version inside the canonical Room save transaction. A stale draft must not overwrite imported/edited/deleted/recreated content. Saving canonical content precedes journal deletion and media-lease release. A crash between these steps may leave a redundant recoverable draft, which must be recognised or reviewed safely; it must not silently overwrite later changes. Discard deletes only the selected journal and releases only its owner. Full saved-library backups and selected sharing exclude private unfinished journals; document this boundary.

Persistent image leases must protect current, undo and redo references, including originals that another canonical edit removes. Add a general draft pin API rather than borrowing print-only owner semantics. Async image/selection imports append to the latest form revision, never the captured pre-import buffer. Undo may remove a visible image while retaining it for redo until save/discard.

## Save, recovery and media

Raw form codecs retain incomplete numbers, separators and authoring intent until canonical validation succeeds. Rejected oversized input has explicit feedback. A stale draft cannot overwrite a changed source; missing parents have an explicit copy-rescue path.

Canonical content and the save receipt commit atomically in Room. Reopening recognises completed saves and cannot replay them over a later edit. Successful save/discard releases only the corresponding journal/media ownership. Original, current and undo/redo image references remain pinned during cleanup, including malformed text that the rich renderer cannot display.

Private unfinished journals and AI work are excluded from library sharing and backups. Study content enters ordinary backups after explicit canonical save. Unreadable private work is retained for recovery and blocks unsafe reclamation rather than becoming an empty successful draft.

See [content recovery](CONTENT_RECOVERY.md), [storage maintenance](STORAGE_MAINTENANCE.md) and [architecture](ARCHITECTURE.md).
