# StudyDesk reference inspection

Reference: https://github.com/ybs294000/StudyDesk at commit `262af8bdfda21a920f2e47d80e40496fc9c91d59`. Cloned separately; not modified or embedded in this repository.

Inspected quiz grading service, attempt-session record and JSON format documentation. The Flutter implementation includes objective and keyword-based short-answer grading, persisted result records and a broader study feature set. This is evidence of available reference material, not proof that its Android build or full feature inventory is correct; Flutter tests/builds were not run because the chosen product remains native Kotlin.

New implementation decisions: integer milli-point grading rather than floating-point awards, explicit multiple-choice partial-credit policy, resumable snapshot attempts with persisted deadlines, transactional completion/revision updates, and strict versioned native import formats. Free-response grading, flashcards, notes and AI remain deferred. Existing StudyDesk JSON files are not automatically compatible with the native format.
