# Revispring product specification

Revispring is an offline-first Android study workspace for organizing material, practicing recall and planning revision. Ordinary study requires no account or Internet connection. Optional user-key AI is disabled by default and uses explicit selected-context requests.

## Library and study

Subjects contain optional chapters/units and collections of quizzes, flashcard decks, Markdown notes, Q&A and revision sheets. Search, tags, backlinks, relationships, favourites, pins and recent items help navigate content. Independent duplicates retain their own progress. Trash and guarded recovery protect accidental deletions.

The quiz engine supports single choice, multiple choice, true/false, numerical answers, fill-in-the-blanks, matching, ordering and descriptive responses, with passages and case studies. Configurations include positive/negative marking, per-question overrides, hint penalties, examination/question timers, shuffling, feedback and named presets. Attempts are resumable snapshots with results, answer review, assessment revisions and retry-incorrect flows. Descriptive self-assessment and AI advice remain distinct from objective grading.

Flashcards support basic, reversed, cloze, typed, constrained native templates, image occlusion and audio cues. Notes render supported Markdown, mathematics, chemistry and private images offline. Q&A and generated revision sheets complement authoring and review.

## Recall and planning

Adaptive, fixed and weekday recurrence can apply at subject, chapter, collection and item scope. Overrides, inclusion/pause, quiet hours, snooze, workload limits and notification controls remain independent of saved history. Focus sessions, reflections, calendar, goals and next-day planning record local study activity.

Exams include dates, syllabus, priorities and milestones. Bounded planning proposals expose unscheduled work and apply without duplicating existing tasks. Local insights distinguish objective accuracy from self-ratings and show activity, weak topics, review forecasts and recommendations without promising learning outcomes.

## Media and documents

Audio notes can be recorded or imported, bookmarked and grouped into ordered chapter playlists. Background playback supports transport controls, speed, repeat, seek and resume. Audio originals and listening metadata are portable.

The PDF workspace preserves private originals, pages, bookmarks and sidecar annotations. Supported extracted text and selected regions can create study material. Android printing supports printable content exports. OCR, transcription and arbitrary PDF editing are outside the current implementation.

## Data ownership

Versioned JSON/CSV and media ZIP bundles validate before transactional publication. Common Markdown/image bundles and legacy/current compressed Anki packages include compatibility previews and warnings. Stable identifiers, original provenance and historical snapshots survive supported updates and transfers. Imports and library sizes are bounded; arbitrary scripts, add-ons and unlimited archives are unsupported.

Durable editor journals, undo/redo, stale-write checks and atomic save receipts protect authoring. Credentials, folder grants and unfinished private AI/editor work are excluded from library backups. Automatic backup is optional and verifies a new copy before pruning managed older copies.

## Interface and accessibility

Study content has priority. Root navigation avoids a repeated app-name toolbar. Material 3 supports Sky/Forest, system/light/dark, custom accents, AMOLED and reading typography/focus mode. Controls use meaningful labels, colour-independent feedback, system font scaling, clear errors and confirmation for destructive actions. Permission denial does not block unrelated tools. Widgets are private by default; shortcuts, keyboard controls and tablet layouts provide additional entry points.

## Acceptance

[The 1.4 matrix](ACCEPTANCE_1_4.md) maps implementation to verification boundaries. [Release evidence](RELEASE_1_4.md) identifies the exact artifact and accepted results. Physical-device acceptance and store publication are separate from emulator verification.
