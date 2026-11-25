# StudyApp portable formats

## JSON

UTF-8 JSON, maximum 20 MiB. Root: `format: "studyapp"`, development `version: 4` (the frozen public 1.2 beta uses v3). Typed collections: subjects, chapters, quizzes, attempts, reviews, reviewLogs, decks, notes, qaBanks, learningStates, learningEvents, sessions, plans and ankiArchives; optional preferences. The Kotlin serializable models in `engine` are the authoritative field definitions. Exports include default fields. V1/v2/v3 StudyApp input is validated and upgraded in memory; v1 must not contain v2-only records, and v1/v2 must not contain v3 timer-alert state. Unknown fields/versions are rejected. V3 adds timer notification preferences and automatic-completion/handled session state; see TIMER_NOTIFICATIONS.md. V4 adds shared Anki provenance archives, optional deck archive references and card origins. Older versions cannot contain those fields. Full backups preserve original common models/notes/card scheduling fields; this storage format alone does not establish APKG import/export integration.

All content references and stable identifiers validate before a transaction. Existing identical IDs merge; conflicting IDs reject the entire import. Historical attempt/review/session snapshots can outlive their source subject/content. Imports preserve IDs; importing the same content as a separate copy requires new IDs. Full backups include progress and history. Per-collection JSON exports include required subject/chapter labels and the current definition, without history or hidden original Anki fields. Selected native ZIP exports can explicitly include matching review history. Use a full-library backup to retain complete original Anki source metadata. They are portable study packs, not a replacement for full backups.

A full backup can include an unfinished study timer; merging two distinct unfinished timers rejects atomically. Preferences require an explicit restore choice. Scheduling is paused by preferences without deleting saved dates. New content-only imports without schedules can be added through Review due. Do not edit stored result snapshots manually; grading-version validation rejects inconsistent results.

## CSV

RFC4180 quoting, UTF-8, CRLF export, v1 rows, maximum 2,000 items and 20 MiB per input. Newlines, commas, quotes and Unicode are supported. IDs are required and unique. Export a definition from the app to obtain an exact template.

Quiz header: `studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json`. Nested values use JSON. Types are SINGLE, MULTIPLE and TRUE_FALSE.

Flashcard header: `studyapp_cards_version,id,front,back,hint`. Row version is 1. Import appends to the selected deck and rejects duplicates atomically.

## Markdown

Import one UTF-8 .md file into a chosen subject/chapter as a note. The filename supplies its title. Body limit is 80,000 characters. Export writes the body as UTF-8, preserving content. Tags, title, source provenance and scheduling require a full JSON backup. Development rendering includes sanitized Markdown/HTML, offline maths, local images and safe native note links; executable HTML and remote resources remain blocked. Standalone Markdown does not supply sibling image bytes. Common Markdown/image ZIPs preserve supported relative assets and grouping; see MARKDOWN_IMPORT.md and SVG_SUPPORT.md.

## Compatibility

StudyDesk JSON and CSV are different formats and are not currently importable. Native full/selected ZIP and common Markdown/image ZIP formats are documented separately. APKG database/provenance foundations are implemented, while app-level Anki workflows remain in progress; no AI schema compatibility is claimed. The 20 MiB full-backup limit is intentional; very large libraries need a future streaming/segmented backup format.
