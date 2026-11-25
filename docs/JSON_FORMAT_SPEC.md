# StudyApp portable formats

## JSON

UTF-8 JSON, maximum 20 MiB. Root: `format: "studyapp"`, development `version: 5` (the frozen public 1.2 beta uses v3). Typed collections: subjects, chapters, quizzes, attempts, reviews, reviewLogs, decks, notes, qaBanks, learningStates, learningEvents, sessions, plans, ankiArchives, recallPolicies and examPresets; optional preferences. The Kotlin serializable models in `engine` are the authoritative field definitions. Exports include default fields. V1/v2/v3/v4 StudyApp input is validated and upgraded in memory; v1 must not contain v2-only records, and v1/v2 must not contain v3 timer-alert state. Unknown fields/versions are rejected. V3 adds timer notification preferences and automatic-completion/handled session state; see TIMER_NOTIFICATIONS.md. V4 adds shared Anki provenance archives, optional deck archive references and card origins. Formats below v4 cannot contain Anki provenance. V5 adds scoped recall policies and named exam presets; formats below v5 cannot claim those records. Full backups preserve original common models/notes/card scheduling fields; common APKG app integration and independent verification are documented in ANKI_COMPATIBILITY.md.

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


## Scoped recall and presets (v5)

recallPolicies contains unique typed scopes: TYPE, SUBJECT, UNIT, QUIZ, QUESTION, DECK, CARD, NOTE, QA_BANK and QA_ITEM. The scope ID must resolve within the same pack; TYPE uses QUIZ/FLASHCARD/NOTE/SHEET/QA. Null inclusion/recurrence/notification/time fields inherit. Explicit exclusion can be overridden by a child inclusion, but an ancestor pause, global/type pause and archived subject suppress scheduled reviews and alerts. ADAPTIVE keeps native intervals, FIXED uses calendar-day intervals and WEEKDAYS uses chosen ISO weekday numbers. Native adaptive progress remains stored when an override is used; Again retains its short relearning retry. Snoozing and notification time do not change review eligibility. Deleted-content policies are pruned transactionally; historical snapshots remain independent.

examPresets contains up to50 distinct, named, validated quiz configurations. A stale edit cannot overwrite a later saved preset. Presets and policies participate in full backups and transactional conflict checking. Selected sharing bundles omit these settings along with personal preferences. Purchase evidence, notification delivery claims and folder grants are never serialized into study packs. UI/worker/Pro conveniences still require their separate integration and acceptance tests.
