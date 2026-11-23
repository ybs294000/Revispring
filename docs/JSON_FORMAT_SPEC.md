# StudyApp portable formats

## JSON

UTF-8 JSON, maximum 20 MiB. Root: `format: "studyapp"`, `version: 3`. Typed collections: subjects, chapters, quizzes, attempts, reviews, reviewLogs, decks, notes, qaBanks, learningStates, learningEvents, sessions, plans; optional preferences. The Kotlin serializable models in `engine` are the authoritative field definitions. Exports include default fields. V1/v2 StudyApp input is validated and upgraded in memory; v1 must not contain v2-only records, and v1/v2 must not contain v3 timer-alert state. Unknown fields/versions are rejected. V3 adds timer notification preferences and automatic-completion/handled session state; see TIMER_NOTIFICATIONS.md.

All content references and stable identifiers validate before a transaction. Existing identical IDs merge; conflicting IDs reject the entire import. Historical attempt/review/session snapshots can outlive their source subject/content. Imports preserve IDs; importing the same content as a separate copy requires new IDs. Full backups include progress and history. Collection exports include the owning subject/chapter and current definition, without history. They are portable study packs, not a replacement for full backups.

A full backup can include an unfinished study timer; merging two distinct unfinished timers rejects atomically. Preferences require an explicit restore choice. Scheduling is paused by preferences without deleting saved dates. New content-only imports without schedules can be added through Review due. Do not edit stored result snapshots manually; grading-version validation rejects inconsistent results.

## CSV

RFC4180 quoting, UTF-8, CRLF export, v1 rows, maximum 2,000 items and 20 MiB per input. Newlines, commas, quotes and Unicode are supported. IDs are required and unique. Export a definition from the app to obtain an exact template.

Quiz header: `studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json`. Nested values use JSON. Types are SINGLE, MULTIPLE and TRUE_FALSE.

Flashcard header: `studyapp_cards_version,id,front,back,hint`. Row version is 1. Import appends to the selected deck and rejects duplicates atomically.

## Markdown

Import one UTF-8 .md file into a chosen subject/chapter as a note. The filename supplies its title. Body limit is 80,000 characters. Export writes the body as UTF-8, preserving content. Tags, title, source provenance and scheduling require a full JSON backup. Rendering supports headings, lists, quotes, emphasis and code; HTML is plain text and links are not fetched.

## Compatibility

StudyDesk JSON and CSV are different formats and are not currently importable. No Anki, ZIP or AI schema compatibility is claimed. The 20 MiB full-backup limit is intentional; very large libraries need a future streaming/segmented backup format.
