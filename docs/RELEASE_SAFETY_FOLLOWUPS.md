# Release safety contracts

The 1.4 implementation includes the following data-safety contracts. Final acceptance status and exact artifacts are recorded in [release verification](RELEASE_1_4.md).

| Contract | Behavior |
| --- | --- |
| Durable editors | Note, sheet, Q&A, question and card journals preserve raw fields, undo/redo, private media and version checks; atomic receipts prevent duplicate saves |
| Explicit bounds | Rejected oversized text produces feedback while retaining accepted input; Unicode boundaries and numerical repair are tested |
| Recovery budgets | Oversized Trash snapshots have an explicit export/acknowledged permanent-removal path; history is retained and permanent removal is never silently substituted |
| Update compatibility | Supported Room/portable upgrades preserve stable IDs, saved content, preferences and historical evidence without clearing data |
| Current-owner completion | Delayed writes, attachments, generated sheets and deleted-parent rescue complete against the resumed owner rather than stale callbacks |
| Private generated work | Frozen source/output references retain images through source deletion and cleanup; explicit save/discard controls ownership |
| Imported tags | Immutable Anki source records remain intact while editable overlays and copied/shared content preserve explicit tag semantics |
| Exact packaging | Minified APK identity, signature, alignment, permissions, compressed Anki and platform runtime behavior require artifact-specific evidence |

Physical microphone audibility, audio routing, OEM notification timing and TalkBack remain device acceptance checks. See [PHONE_TEST_1_4.md](PHONE_TEST_1_4.md).
