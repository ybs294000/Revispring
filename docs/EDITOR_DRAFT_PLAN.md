# Private authoring journals and undo — implementation plan

Not implemented yet. This records the next Phase Six work; current recovery evidence belongs in CONTENT_RECOVERY.md. A retained missing-source pointer or Compose saved-state text is not a durable draft journal.

## Engine contract

Use versioned, non-recursive editor records with an editor kind, target/parent IDs, immutable original source hash (or absence for new content), revision, current bounded JSON form state and verified undo/redo text patches. Screen-specific form codecs preserve incomplete fields without treating them as valid canonical definitions. Never store an arbitrary StudyPack/workspace or credentials in a draft.

Patches store a UTF-16 offset, removed/inserted strings and before/after digests. Longest-prefix/suffix boundaries must never split surrogate pairs; strict UTF-8 round-trip validation prevents silently replacing isolated surrogates. Undo/redo checks the current digest and exact replaced span before applying. New edits clear redo. Coalesce typing only within the same field and a short monotonic non-negative time window; field changes, attachments and explicit actions start a new step. Bound steps and patch bytes; drop only the oldest undo steps when necessary, never silently discard current authored text.

Initial budgets to verify against valid maximum forms: 2 MiB current form, 2 MiB undo/redo patches, 100 steps, 20 drafts and 32 MiB total private storage. Budgets are explicit errors, not permission to evict another draft. Oversized persistence failures leave the editor buffer available and visibly unsaved. Keep the pure engine independently tested with Unicode, malformed patches, redo branches, coalescing boundaries, clock rollback and size limits.

## Native storage and lifecycle

Use an AtomicFile journal under Android noBackupFilesDir, with bounded strict decoding and explicit version/integrity checks. File names derive from validated small IDs/hashes inside that directory. Retain unreadable files for explicit recovery instead of returning an empty successful draft. Store only IDs, preview flags and small controls in Android saved state; large form state stays in the retained ViewModel session and journal. On reopening, load the journal before enabling editing so a late disk read cannot replace new typing.

Update the in-memory form immediately; persist ordered revisions on IO. Serialize writers and reject stale revisions. Expose the acknowledged disk revision, persistence failures and a flush boundary; do not label pending writes as saved. Flush on lifecycle transitions. Verify actual file close/reopen and process-death recovery, not only activity recreation.

Compare the original source version inside the canonical Room save transaction. A stale draft must not overwrite imported/edited/deleted/recreated content. Saving canonical content precedes journal deletion and media-lease release. A crash between these steps may leave a redundant recoverable draft, which must be recognised or reviewed safely; it must not silently overwrite later changes. Discard deletes only the selected journal and releases only its owner. Full saved-library backups and selected sharing exclude private unfinished journals; document this boundary.

Persistent image leases must protect current, undo and redo references, including originals that another canonical edit removes. Add a general draft pin API rather than borrowing print-only owner semantics. Async image/selection imports append to the latest form revision, never the captured pre-import buffer. Undo may remove a visible image while retaining it for redo until save/discard.

## Rollout and acceptance

Integrate notes/sheets first using a reusable editor session, then questions, native/simple cards and Q&A authoring, including raw numeric/form fields. Generated sheet drafts must enter the durable store before navigation. Provide explicit resume/discard management, undo/redo controls, save-conflict explanations and accessible persistence status. General editing undo is separate from Trash restoration.

Tests must cover maximum note length without Binder payload text, concurrent source changes, stale writer ordering, atomic-write failure, disk corruption/version rejection, real reopen/process recovery, asynchronous image insertion after intervening typing, lease protection through cleanup, undo/redo across reopen and safe canonical save/discard. Include native storage tests and focused Compose flows before limited visual inspection. Preserve the verified private APK checkpoints and the public 1.3 baseline.


## Save acknowledgement and image ownership details

Canonical save completion must use a request-bound Room receipt observed by the current UI owner, following duplication/recovery rather than an old activity callback. Record only operation ID, target, draft revision and source/saved hashes, never unfinished form content. Commit the canonical definition and receipt together; acknowledge the disk journal and release pins afterward. A reopened journal can detect a committed save even if the process died before cleanup. Never reapply that older save over newer canonical edits. Disable edits only for an actual canonical save; ordinary typing should remain possible during asynchronous attachment import, whose completion reads the latest session revision.

Do not reuse ImageStorage.pinForPrint for drafts: it has print-only budgets and interrupted-job reclamation. Add a batch draft lease operation with one validated journal write, protecting current and undo/redo references without one read/write per image. Maintain the existing database-then-image-lock ordering used by maintenance. Acquire pins before publishing the durable draft, preserve previous owner pins if a resumed write fails, and disclose missing assets without preventing text repair. A corrupt journal must not cause cleanup to drop its retained owner pins.
