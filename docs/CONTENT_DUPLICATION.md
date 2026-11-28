# Independent content copies — development

Duplicate a quiz, flashcard deck, note/revision sheet or Q&A bank from its Organize screen. This private checkpoint passes 282 JVM tests and 21 focused native tests per API26/API37 emulator; the full Phase Six release remains unfinished.

## Copy boundaries

Collection, question, option, blank, matching-item, passage/context, native-group, card and recall-prompt identities are freshly allocated. Correct-answer maps/order and shared passage grouping are remapped together. Active native variants keep their current order; absent cloze/occlusion variants are not resurrected. Native authoring/typed guidance and immutable audio/image references remain supported. Immutable binary files are reused rather than modified.

Authoring content, quiz configuration/marking/hints, note tags and direct metadata tags are preserved. Manual relationships copy only when both endpoints belong to the same copied collection. Embedded note/document links and source citations keep their existing targets. External manual relationships are omitted and disclosed.

Original attempts, assessments, ratings, schedules, personal shortcuts and recall overrides are not duplicated. The repository creates fresh learning schedules using the existing content-save path; folder recall settings still inherit. Existing source history and schedules remain unchanged.

Imported Anki decks are explicitly copied as rendered native cards without original Anki fields/templates/provenance. Their original decks/archives remain unchanged. This avoids falsely assigning new native card IDs to old archive records.

## Transaction and interruption handling

The dialog previews a current source title and SHA256 version on a worker. Only a small version/title/name/flag set enters Android saved state. Confirmation checks the current source definition against that version inside the same Room transaction as fresh content, schedules and metadata. Changed/deleted sources reject instead of making a stale copy. IDs are checked against current and historical content identities; malformed or colliding factories reject.

The engine produces a validated, bounded content-only plan with required parents/audio descriptors and no private study history. It does not write storage or invoke UI. Passing repository/UI/portable evidence is recorded in VERIFICATION.md. Trash/restore, authoring undo and durable draft journals remain separate required work; duplication is not recovery.


## Durable completion receipts

Each confirmation has a small saved operation UUID which is also the new collection's ID. One transaction stores the content, fresh schedules, direct metadata and a typed receipt binding source/version/title to the result. Repeating the same request returns that existing copy even if the source has since changed; changing the request rejects. A removed result is not recreated. IDs still occupied by content/history reject reuse when an old receipt has expired.

The current dialog owner observes Room's receipt, rather than relying on a callback captured by an activity that may have been destroyed. This allows recreation while a copy waits for storage without creating another copy or leaving a stale dialog. Native acceptance explicitly blocks the writer, recreates, then releases it and checks one committed result. Both emulators pass this interrupted-copy check; see VERIFICATION.md.

Receipts are private technical state, bounded to the last 1,000 insertions; clock rollback does not evict a just-created receipt. Full backups retain them and selected sharing omits them. Receipt retention does not delete attempts, assessments, study events or content. This uses an additive workspace payload field, with no SQL schema reset.
