# Revispring 1.4 acceptance matrix

This is the final scope checklist, not a statement that a running test has already passed. Final artifact identity and accepted results belong in RELEASE_1_4.md and VERIFICATION.md. Earlier checkpoints remain separate evidence.

| Planned area | Implemented behavior | Verification boundary |
| --- | --- | --- |
| Learning intelligence | Objective versus self-rated evidence, heatmaps, weekly comparisons, subject/unit topic evidence, weak topics, due forecast, actionable suggestions | Pure analytics/time-zone/sample-size checks, native analytics UI |
| Exams | Exam entities, dates/countdowns, syllabus, priorities, milestones, bounded automatic plans and stale-safe application | Engine planning/budgets, Room/portability, authoring/recreation UI |
| Assessments | Single/multiple/true-false plus numerical, blanks, matching, ordering and descriptive answers; passages/cases, timers, marking, hints, snapshots, review/retry | Independent grading/versioned import, storage/interruption/UI, complete self-assessment revision history |
| Flashcards | Basic, reverse, cloze, constrained native templates, typed answers, image occlusion, front/back audio excerpts | Pure variants/comparison, native masks/audio/history, durable raw editor and process checks |
| Notes and recall | Markdown/math/images, subject/chapter organization, relative-image bundles, internal links, Q&A and revision sheets, generated sheets | Renderer/import validation, private media ownership, canonical-save and deleted-parent rescue |
| Audio study | Record/import, bookmarks/listening notes, chapter playlists/reordering, speed/seek/repeat/resume, foreground media service and background controls | Real player/native container/service checks; microphone audibility/headset/OEM acceptance on phone |
| Documents | Private PDF originals, page reader/zoom, bookmarks, sidecar highlights/annotations, supported extracted passages/crops to study content | Native PDF/selection/attachment portability and render tests; no OCR or arbitrary PDF editing promise |
| Connected knowledge | Bounded full-text search, normalized unified/inherited tags, original Anki tags with editable note-variant overlays, backlinks, relationships and optional accessible graph | Pure search/metadata/portable-copy tests, Room stale checks and UI navigation |
| Content safety | Favourites/pins/recent, independent duplicates, Trash/restore, explicit export/permanent removal, editor undo/redo and durable journals | Atomic rollback, version checks, deletion budgets, history/media preservation and actual process stops |
| Optional AI | User-key Groq generation, revision, explanations/advisory evaluation, selected-context preview, opt-in local study profile, encrypted key, cancellation/errors/recovery | Synthetic unit/native transports; separately recorded real synthetic Groq acceptance; no more calls with exposed key |
| Appearance and reading | System/light/dark, Sky/Forest, custom contrast-adjusted accent, AMOLED, typography/width and focus reading | Preferences/contrast tests, recreation, focused visual inspection and phone check |
| Planning and motivation | Calendar, goals, optional evidence-derived achievements, focus sessions/reflections/next-day plans | Engine date/budget tests, saved-plan/calendar UI; no learning-outcome guarantees |
| Discoverability and storage | Dismissible welcome/tour, explicitly added sample library, bounded storage scan, verified manual/automatic backups | No fabricated study history, original-media preservation, retention/access/recovery tests |
| Android integration | Permission explanations and optional requests, study reminders, timer completion, private-default widget, shortcuts, keyboard/root navigation and tablet layouts | Actual bound widget and native APIs, permission/notification/interruption checks, font/window visual checks |
| Interoperability | Versioned JSON/CSV, portable ZIP media, common Markdown bundles and legacy/current Anki import/export, immutable attempts/source provenance | Independent fixtures, migration/round trips and final minified compressed-Anki acceptance |
| Monetization | Default unlocked distribution, no ads/tracking/backend; separate prepared one-time Play purchase adapter | Paid SDK excluded from default APK. Live purchases need owner Play configuration/license testing and are not represented as accepted |

All ordinary study is offline. Optional AI alone requires network and an eligible personal provider account/key. No cloud sync, mandatory account, transcription, OCR, arbitrary Anki add-ons/scripts or unlimited archives are promised.

Owner-only gates: physical phone/OEM/TalkBack and actual microphone/audio-route testing; Play account, signing identity, store listing/policy declarations, required tester/review steps and any future live purchase tests. See PHONE_TEST_1_4.md. These gates must not be described as emulator successes.
