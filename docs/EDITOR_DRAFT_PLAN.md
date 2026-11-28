# Private authoring journals and undo — core status and integration plan

The pure undo core, private draft envelope and native atomic file store are implemented. Editors are not connected to them yet; there are no user-visible general undo/resume-draft controls in the current app. The integration/lifecycle/media/save-acknowledgement sections below remain required work. See CONTENT_RECOVERY.md for separate completed Trash checks. A retained missing-source pointer or Compose saved-state text is not a durable draft journal.

## Engine contract

Use versioned, non-recursive editor records with an editor kind, target/parent IDs, immutable original source hash (or absence for new content), revision, current bounded JSON form state and verified undo/redo text patches. Screen-specific form codecs preserve incomplete fields without treating them as valid canonical definitions. Never store an arbitrary StudyPack/workspace or credentials in a draft.

Patches store a UTF-16 offset, removed/inserted strings and before/after digests. Longest-prefix/suffix boundaries must never split surrogate pairs; strict UTF-8 round-trip validation prevents silently replacing isolated surrogates. Undo/redo checks the current digest and exact replaced span before applying. New edits clear redo. Coalesce typing only within the same field and a short monotonic non-negative time window; field changes, attachments and explicit actions start a new step. Bound steps and patch bytes; drop only the oldest undo steps when necessary, never silently discard current authored text.

Implemented core/store budgets: 2 MiB current text, 2 MiB undo/redo patches, 100 steps, 20 drafts and 32 MiB total published private storage. A serialized file is capped at 16 MiB. Screen-specific maximum-form coverage remains required during integration. Budgets are explicit errors, not permission to evict another draft. Oversized persistence failures leave the editor buffer available and visibly unsaved. Keep the pure engine independently tested with Unicode, malformed patches, redo branches, coalescing boundaries, clock rollback and size limits.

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


## Storage contract now implemented

TextJournal/TextEdits/TextPatch provide exact guarded undo/redo, field/time-limited coalescing, redo branching, explicit dropped-step accounting and strict Unicode checks. EditorDraft/DraftFormat add four typed editor identities, frozen source-version metadata and a separate versioned private format. Neither model is part of StudyPack or workspace backups. Screen form codecs and actual canonical-save conflict checks are still pending.

DraftStore uses noBackupFilesDir, platform AtomicFile and a cross-instance lock. Whole-file SHA256 compare-and-set tokens protect every update/discard. Identical write retries are idempotent; changed equal/older revisions, changed identity, late writes after discard and duplicate editors reject. Count/byte exhaustion never evicts another record. Cancellation during a chunked write calls failWrite. Discard verifies all platform backing files are gone before success, permitting a future controller to release only that owner's image pins. Corrupt/unrecognised-version files remain visible as retained problems; explicit unreadable discard refuses a now-readable repaired file. Existing-file duplicate checks are lazy to avoid retaining every large form during a write.

Native tests close/reopen actual file stores and simulate interrupted on-disk AtomicFile state. They do not yet prove an editor UI survives actual process death. Source hash metadata is frozen, but enforcement against Room content, persistent image pin ownership, saved-operation receipts, form schema integration, resume/discard management and all editor controls remain required before this is called an implemented app feature.


### Undo and private draft storage foundation — 2026-11-28

312 JVM tests pass, zero failures/errors/skips. Thirteen new tests cover exact undo/redo and redo branching; per-field/time-limited typing coalescing; cancellation of a typing group; clock rollback; malformed digests/spans/chains/versions; step/byte limits without losing current work; strict UTF-8 and complete surrogate boundaries; Unicode group metadata; serialization/reopen; and seeded edit sequences. EditorDraft/DraftFormat cover all four editor kinds, target/parent identity, frozen source-version metadata and bounded strict private decoding.

Eight new native DraftStore tests pass on each disposable API26/API37 emulator, zero failures/errors/skips, against the exact final debug APK. Actual on-disk reopen retains Unicode undo/redo and identity. Whole-file compare-and-set tokens reject stale/forked writes and late resurrection after discard, while identical retries are idempotent. Cancellation during a chunked platform AtomicFile write restores the acknowledged version; an unfinished platform AtomicFile state also reopens its committed version. Corrupt/unknown-version files are kept, explicit unreadable discard protects other records and refuses a repaired readable file, and count/32 MiB budget exhaustion does not evict existing work. Actual process-kill/editor UI recovery is not yet covered by these file-state simulations.

Build/test APK assembly and lint pass (0 errors, 10 existing warnings). Final build/lint: logs/phase-six/20261128-140701-944-draft-unicode-metadata-final.log. Native: 20261128-141038-066-phase6-draft-store-final-api26.log and 20261128-141129-996-phase6-draft-store-final-api37.log. Reports: artifacts/verification/phase6-draft-store-final. Initial engine evidence: 20261128-134744-643-text-journal-core.log; initial storage build: 20261128-135311-769-editor-draft-storage-build.log. The final run includes the later direct-patch and typing-group Unicode guards.

These are reusable core/storage foundations, not an implemented general editor feature. Notes/sheets, questions, cards and Q&A still need session/controller/form integration, resume/discard controls, source-conflict checks in Room, durable canonical-save acknowledgements, persistent image ownership and real lifecycle/process interruption coverage. Current editors still use their earlier saved-state forms. See EDITOR_DRAFT_PLAN.md; no user-visible undo/draft claim or full Phase Six completion is made. Ordinary study stays offline; no dependency, permission, backend, key service or public release was added.
