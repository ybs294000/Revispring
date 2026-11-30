# Changelog

## 1.4.0 — unreleased, Phase Six in progress

- Add reading typography/width/focus mode, contrast-adjusted custom accents and AMOLED dark surfaces; configurable goals, optional achievements and calendar; optional onboarding/examples and storage usage; private-by-default native widgets, launcher shortcuts, keyboard navigation and wide-screen rails.

- Add optional user-key Groq study generation, explanations, advisory feedback and guarded note revision, with selected-text preview, cancellation, private recovery, encrypted keys and atomic save receipts. Add a local study profile explicitly included per request. Real synthetic note generation and Android quiz generation/save/grading are verified; ordinary study stays offline. Use type-specific strict quiz schemas and retain malformed-provider regression coverage.

- Add durable note/sheet, question and Q&A drafts, undo/redo, Settings resume/discard, guarded transactional saves and conflict-to-copy recovery, including image retention, raw tag/keyword/numeric editing, canonical save under private-storage exhaustion and safe unreadable-file discard. Add native flashcard journals with raw audio/image bounds, whole-group conflict rescue, stable variant reanchoring, image pins and process-safe save receipts.

- Harden source deletion, restoration and bulk selection across activity recreation and blocked database writes. Verify original Anki archives and partial-group image masks through Trash, cleanup and fresh backups; improve the labelled recovery checkbox touch target.

- Add bounded Trash, guarded restore/permanent removal and atomic recovery receipts across subject/chapter/collection/item deletion, with preserved schedules/history and portable backups. Further interruption/media acceptance remains in progress.
- Reconcile deleted audio sources in the background player, pause an actively deleted track, preserve playback when removing queued tracks and prevent automatic playback after restoration.

- Add independent quiz/deck/note/Q&A copies with remapped identities, fresh progress, atomic metadata and durable interruption-safe completion receipts.

- Add transparent seven-day comparisons with separate objective/self-rated evidence, sample sizes, local date ranges and partial-day disclosure.

- Add bounded offline cross-content search, inherited/direct tags, favourites, pins, recent shortcuts, backlinks, authored relationships and an optional accessible concept map. Preserve native export metadata and disclose text/Anki omissions.

- Add bounded offline printable notes/sheets/cards/Q&A/quizzes with explicit answer/hint controls, verified image ownership, Android Save as PDF and interruption cleanup.
- Add subject/unit PDF reading, zoom, bookmarks, sidecar highlights/notes, bounded line extraction, cropped passage notes/cards and original/bundle exports. Restore card-preview recreation after asynchronous preparation.
- Add the versioned workspace, additive Room 5→6 upgrade, local learning insights and exam/syllabus planning.
- Add imported/recorded audio notes, bookmarks, playlists, Media3 background playback and recoverable finished recording drafts.
- Add native image-occlusion authoring with drag/numeric bounds, immutable static masks, image/history reachability and portable metadata. Bound editor saved state and reuse parsed cloze data for large native groups.
- Add bounded front/back audio flashcard excerpts, explicit clip playback, independent playlist resume, immutable historical cues and selected original-audio bundle preservation.
- Add native cloze/reverse/template flashcard authoring, typed-recall guidance, stale-safe group editing and portable CSV v2 metadata.
- Add numerical, fill, matching, ordering and descriptive assessment authoring/review, passages/cases, CSV v2 and immutable appended self-assessment history.
- Add verified portable binary attachments and audio bundle restore. These intermediate changes do not complete the accepted Phase Six scope; see docs/PHASE_SIX.md for remaining work and precise test evidence.

## 1.3.0 — unlocked beta candidate, 2026-11-26

- Add testable Markdown/math sanitization, Anki template/cloze and package metadata foundations; vendor offline KaTeX/mhchem assets. Add restricted offline mathematical rendering and editor previews across quizzes, flashcards, notes, Q&A and historical snapshots.
- Add Room schema 3 and checksum-verified chunk storage for large collections/history, preserving schema 1/2 migration paths.
- Add independently Anki-generated format fixtures, native decompression and multi-megabyte storage tests.
- Add private raster-image staging/deduplication, integrity-checked local renderer serving and bounded ZIP staging with path/conflict/CRC/cancellation checks. Add Settings actions for full-library native bundle export/import, including historical images, preview, cancellation and conflict rechecks. Add common Markdown/image ZIP import patterns from Obsidian/Notion exports, folder mapping and full warning previews, stable source-path IDs and safe native note links. Add image attachment actions across editors, meaningful descriptions and a native zoomable inspection gallery. Preserve current drafts across asynchronous attachment import and recreation; repair damaged image objects from validated identical bytes. Common legacy/current Anki workflows are included.
- Add selected subject/chapter/collection bundles with required parent labels and images, opt-in matching history, saved picker scope and destination validation before writing. Personal settings/plans/focus reflections stay out of these sharing exports.
- Add bounded plain SVG attachments, offline image display and native/Markdown bundle restoration with exact byte identity; reject active/external content and excessive reference expansion.
- Add staged legacy/current APKG import/export with explicit native progress choices, common Basic/reversed/cloze models, stable note GUIDs and shared original metadata. Add additive Room schema 4 and JSON format 4 with older-format compatibility. Preserve source progress on unchanged reimport and include original local media in full backups. Sanitize imported/exported HTML and styles; keep literal Markdown/code and multiline TeX intact. Independently verify actual Android-produced packages in official Anki; see docs/ANKI_COMPATIBILITY.md for passing evidence and unfinished release work.
- Add scoped recall inheritance/pause, adaptive/fixed/weekday recurrence, independently timed reminder slots and snoozing, durable deduplicated/throttled digests, preserved progress through moves/pauses, format 5 and additive schema 5. Retain suspended Anki pause intent across upgrades and progress export.
- Add named exam presets with attempt snapshots, atomic stale-safe bulk collection moves/deletes and optional verified automatic backups with persisted folder grants and safe retention.
- Add coherent payload/media cleanup with persistent editor/import pins and historical reachability. Verify 10,000-card import/reopen/edit/backup flows and expand deck/CSV limits within byte bounds.
- Prepare a separately enabled one-time Play upgrade with signed receipt verification, encrypted no-backup caching, pending/restore/ack retry handling and free core access. Exclude the Play SDK from the fully unlocked beta/free fallback; no live purchase is claimed.
- Preserve the public 1.2 beta and original assets. New 1.3 artifacts are packaged separately; see docs/RELEASE_1_3.md for final evidence and owner-controlled publication gates.

## 1.2.0 — release candidate, 2026-11-23

- Add optional durable focus/break completion notifications using native alarms, user-granted precision access and WorkManager recovery, with permission/quiet-hour handling, stale-job suppression and session navigation.
- Add JSON format v3 for timer delivery state; retain v1/v2 import and suppress historical alerts on restore.
- Enforce cross-content IDs and consistent revision state across edits, old attempts, duplicate actions and archived subjects.
- Protect completed attempts and unsaved reflections; retain discard dialogs and drafts through recreation.
- Count overlapping operations, reject stale import previews, accept UTF-8 BOM and guard duplicate saves.
- Adopt the Revispring display name, original adaptive/themed icon, Sky and Forest palettes, compact navigation and an optional permissions explanation page.
- Use a readable bottom navigation menu at large font sizes, clear note editor focus on save and avoid a misleading zero-point hint penalty label.
- Wrap controls for large text and expand boundary, Room, file I/O, permission, scheduling and UI tests.

## 1.1.0 — release candidate, 2026-11-22

- Add flashcards, Markdown notes, Q&A recall and editable local revision sheets.
- Share revision quotas across quizzes and other study content, with independent switches and snapshot history.
- Add durable focus/break/stopwatch sessions, reflections, daily plans and plan-aware reminders.
- Add v2 full backups, CSV cards and Markdown notes; preserve v1 backup compatibility.
- Migrate Room schema 1 to 2 without dropping existing quiz data.
- Expand engine, migration, transaction, file-provider and end-to-end UI verification.

## 1.0.0 — release candidate, 2026-11-21

- Native Kotlin/Compose Material 3 Android app with light, dark and system themes.
- Subjects and chapters, quiz authoring and three objective question types.
- Configurable marking, per-question overrides, hints, timers, shuffling and feedback.
- Resumable attempts, immutable question/grade snapshots, result history and retry incorrect/skipped.
- Spaced revision, four-rating reviews, daily limits and local notification reminders with quiet hours.
- Versioned JSON backups/quiz packs, CSV question exchange and transactional validation.
- Independent JVM engine, Room persistence and emulator integration tests.

Flashcards, notes and Q&A are deferred. No store publication has occurred.
