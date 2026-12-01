# Recovery transaction design

Current deletion and recovery operations share an atomic snapshot boundary. The engine validates definitions, budgets and conflicts; Android repositories commit snapshots, current-content changes and request-bound receipts together. User-visible flows are described in [content recovery](CONTENT_RECOVERY.md).

## Deletion

Subject, chapter, collection and child-item deletion retain the supported recovery payload and media references in Trash. Subject deletion removes current content/schedules while preserving historical evidence. Chapter deletion detaches surviving content; recovery compares post-delete versions before reattaching and reports later edits that take precedence.

Card groups preserve original masks, audio excerpts, Anki provenance and group versions. Bulk operations revalidate the current selection and publish atomically. Audio, playlists, documents and exams use the same stale-safe ownership boundaries.

## Restore and permanent removal

Restore validates parent/group IDs, positions, current versions and complete portable budgets before changing content. Later edits are never silently overwritten. Request-bound receipts make interrupted/repeated operations idempotent.

Oversized recovery snapshots offer explicit export and an acknowledged permanent-removal alternative. The app never silently substitutes permanent deletion, evicts older Trash or rewrites historical evidence. Storage cleanup follows all retained snapshot and private-draft references.

Native rollback, stale-writer, recreation, budget and media-ownership checks are listed in [verification](VERIFICATION.md).
