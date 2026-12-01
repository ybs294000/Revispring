# Revispring portable formats

## JSON

Revispring retains the `studyapp` interchange identifier for compatibility. Current exports use format6; supported earlier versions remain readable.

UTF-8 JSON, maximum 20 MiB. Root: `format: "studyapp"`, current `version: 6` (the frozen public 1.2 beta uses v3). Typed collections: subjects, chapters, quizzes, attempts, reviews, reviewLogs, decks, notes, qaBanks, learningStates, learningEvents, sessions, plans, ankiArchives, recallPolicies and examPresets; optional preferences. The Kotlin serializable models in `engine` are the authoritative field definitions. Exports include default fields. V1/v2/v3/v4 StudyApp input is validated and upgraded in memory; v1 must not contain v2-only records, and v1/v2 must not contain v3 timer-alert state. Unknown fields/versions are rejected. V3 adds timer notification preferences and automatic-completion/handled session state; see TIMER_NOTIFICATIONS.md. V4 adds shared Anki provenance archives, optional deck archive references and card origins. Formats below v4 cannot contain Anki provenance. V5 adds scoped recall policies and named exam presets; formats below v5 cannot claim those records. Full backups preserve original common models/notes/card scheduling fields; common APKG app integration and independent verification are documented in ANKI_COMPATIBILITY.md.

All content references and stable identifiers validate before a transaction. Existing identical IDs merge; conflicting IDs reject the entire import. Historical attempt/review/session snapshots can outlive their source subject/content. Imports preserve IDs; importing the same content as a separate copy requires new IDs. Full backups include progress and history. Per-collection JSON exports include required subject/chapter labels and the current definition, without history or hidden original Anki fields. Selected native ZIP exports can explicitly include matching review history. Use a full-library backup to retain complete original Anki source metadata. They are portable study packs, not a replacement for full backups.

A full backup can include an unfinished study timer; merging two distinct unfinished timers rejects atomically. Preferences require an explicit restore choice. Scheduling is paused by preferences without deleting saved dates. New content-only imports without schedules can be added through Review due. Do not edit stored result snapshots manually; grading-version validation rejects inconsistent results.

## CSV

RFC4180 quoting, UTF-8, CRLF export, legacy v1 rows (advanced definitions use v2 as described below), maximum 2,000 items and 20 MiB per input. Newlines, commas, quotes and Unicode are supported. IDs are required and unique. Export a definition from the app to obtain an exact template.

Quiz header: `studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json`. Nested values use JSON. Types are SINGLE, MULTIPLE and TRUE_FALSE.

Flashcard header: `studyapp_cards_version,id,front,back,hint`. Row version is 1. Import appends to the selected deck and rejects duplicates atomically.

## Markdown

Import one UTF-8 .md file into a chosen subject/chapter as a note. The filename supplies its title. Body limit is 80,000 characters. Export writes the body as UTF-8, preserving content. Tags, title, source provenance and scheduling require a full JSON backup. Rendering includes sanitized Markdown/HTML, offline maths, local images and safe native note links; executable HTML and remote resources remain blocked. Standalone Markdown does not supply sibling image bytes. Common Markdown/image ZIPs preserve supported relative assets and grouping; see MARKDOWN_IMPORT.md and SVG_SUPPORT.md.

## Compatibility

StudyDesk JSON and CSV are different formats and are not currently importable. Native full/selected ZIP and common Markdown/image ZIP formats are documented separately. Legacy/current Anki import/export is documented in ANKI_COMPATIBILITY.md. StudyDesk AI schemas are not interchangeable with Revispring formats. The 20 MiB full-backup limit is intentional; very large libraries need a future streaming/segmented backup format.


## Scoped recall and presets (v5)

recallPolicies contains unique typed scopes: TYPE, SUBJECT, UNIT, QUIZ, QUESTION, DECK, CARD, NOTE, QA_BANK and QA_ITEM. The scope ID must resolve within the same pack; TYPE uses QUIZ/FLASHCARD/NOTE/SHEET/QA. Null inclusion/recurrence/notification/time fields inherit. Explicit exclusion can be overridden by a child inclusion, but an ancestor pause, global/type pause and archived subject suppress scheduled reviews and alerts. ADAPTIVE keeps native intervals, FIXED uses calendar-day intervals and WEEKDAYS uses chosen ISO weekday numbers. Native adaptive progress remains stored when an override is used; Again retains its short relearning retry. Snoozing and notification time do not change review eligibility. Deleted-content policies are pruned transactionally; historical snapshots remain independent.

examPresets contains up to50 distinct, named, validated quiz configurations. A stale edit cannot overwrite a later saved preset. Presets and policies participate in full backups and transactional conflict checking. Selected sharing bundles omit these settings along with personal preferences. Purchase evidence, notification delivery claims and folder grants are never serialized into study packs. UI and worker integration evidence is recorded separately in VERIFICATION.md.


## Version 1.4 / format6 extensions

Version1.4 writes StudyApp JSON format6 and accepts supported earlier versions; the preserved1.3 APK accepts formats through5. A workspace extension contains exams, audio descriptors/notes/playlists and immutable descriptive assessment revisions. Full history retains original attempt grade/result snapshots; later self scores are separate sequenced records. Binary ZIP version2 carries original audio/PDF files in addition to images; version1 remains readable. JSON has text, metadata and references, not the binary content. Use a portable ZIP for complete media backup; JSON import previews warn about absent files.

Question types add NUMERICAL, FILL_BLANKS, MATCHING, ORDERING and DESCRIPTIVE. Their definitions use numerical tolerances, labeled blanks with accepted answers, stable-ID matching lists/maps, a correct ID order, or a descriptive model/rubric. An optional context embeds a passage/case ID, title, text and kind. Grading version1 remains valid for original choices; new-type attempts use version2. Written responses without an assessment are pending and cannot claim Passed. Self-assessed derived results are labeled and original completion results remain accessible.

CSV continues to read the original nine-column version1 header. Export automatically uses version2 when structured types or a passage are present, adding one column:

```text
studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json,question_extras_json
```

Every row under that header has version2. question_extras_json is an object containing the optional numerical, blanks, matching, correctOrder, descriptive and context fields. It has the same definitions as the corresponding JSON question. Other choice columns remain present; structured questions use empty options/correct IDs except ordering, which uses its item options and an independent correctOrder list. Nested JSON must be RFC4180-quoted; multiline text and quotes round-trip. Use an app export as the exact template. Version1 cannot silently carry new types, and CSV does not carry quiz configuration or attempt/assessment history.

Minimal numerical question in a format6 study pack:

```json
{
  "format": "studyapp",
  "version": 6,
  "subjects": [{ "id": "science", "name": "Science" }],
  "quizzes": [{
    "id": "decimal-practice", "subjectId": "science", "title": "Decimals",
    "questions": [{
      "id": "three-tenths", "prompt": "Enter three tenths.", "type": "NUMERICAL",
      "numerical": { "expected": "0.3", "absoluteTolerance": "0", "relativeTolerancePercent": "0" }
    }]
  }]
}
```

Numerical input uses bounded finite decimal/scientific notation. Fill comparisons use NFC, collapsed whitespace and optional case sensitivity. Optional partial credit applies to matching, ordering and blanks as well as the existing multiple-choice policy. Word targets guide descriptive responses; they do not automatically assign correctness. See ASSESSMENT_POLICY.md for exact rules and preservation guarantees.

Phase Six format6 card extensions: optional native source/variant/template, typed alternatives/case policy and frontAudio/backAudio (assetId, startMs, endMs, label). Learning snapshots retain typed policy and cues. Audio descriptors live in workspace.attachments; ZIP v2 includes original bytes, while JSON/CSV v2 are references only. Unknown/missing/wrong-kind/out-of-bounds cues reject before import transaction writes. Flashcard CSV v1 is still emitted for ordinary cards; v2 adds card_extras_json to preserve native/typed/audio definitions.

Native image-occlusion sources in format6 retain imageId/description/originalImage, 1–20 normalized regions with stable ordinals and answers, maskedImages and renderedFor geometry digest. Geometry uses integer bounds 0–10,000. Masks must match the geometry key before a card validates; all original/derived image bytes are included by native ZIP reachability, even when a generated variant is currently absent. JSON/CSV alone carry references, not pixels.
