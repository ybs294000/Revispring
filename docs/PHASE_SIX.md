# Revispring 1.4 feature and integration guide

Version 1.4 extends the offline workspace with learning insights, exam planning, advanced assessments/cards, audio, documents and connected study material. The protected 1.3 artifacts remain a separate historical baseline. Exact current acceptance belongs in [RELEASE_1_4.md](RELEASE_1_4.md) and [VERIFICATION.md](VERIFICATION.md).

## Feature areas

| Area | Behavior | Reference |
| --- | --- | --- |
| Learning insights | Activity heatmaps, objective/self-rated evidence, weak topics, workload forecasts and recommendations | [Metrics](LEARNING_METRICS.md) |
| Exams and plans | Syllabus, dates, priorities, milestones and bounded, stale-safe planning | [Feature matrix](ACCEPTANCE_1_4.md) |
| Assessments | Eight question types, cases/passages, historical grading and self-assessment revisions | [Assessment contract](ASSESSMENT_POLICY.md) |
| Flashcards | Cloze, reverse, templates, typed answers, image occlusion and audio cues | [Native flashcards](NATIVE_FLASHCARDS.md) |
| Audio | Recording/import, bookmarks, ordered playlists and background media controls | [Audio study](AUDIO_STUDY.md) |
| Documents | PDF pages, bookmarks, annotations, selected passages/regions and printable exports | [Documents](DOCUMENT_WORKSPACE.md), [printing](PRINTING.md) |
| Connected library | Search, tags, links, relationships, graph, favourites, pins and recent content | [Knowledge workspace](KNOWLEDGE_WORKSPACE.md) |
| Recovery | Independent copies, Trash, explicit permanent removal and durable editors | [Recovery](CONTENT_RECOVERY.md), [duplication](CONTENT_DUPLICATION.md) |
| Optional AI | Selected-context generation/revision/advice, local profile and encrypted personal key | [BYOK integration](BYOK_INTEGRATION.md) |
| Android experience | Permission explanations, timer/reminder notifications, typography, widgets, shortcuts and tablet support | [Product specification](PRODUCT_SPEC.md), [timer alerts](TIMER_NOTIFICATIONS.md) |

## Integration invariants

The JVM-only engine owns deterministic grading, schedules, analytics, validation and planning. Room operations are atomic; schema6 and portable JSON6/binary-bundle2 preserve supported older data. Stable IDs, immutable attempt evidence, original Anki archives and private attachment reachability remain intact across edits, duplicates, deletion, restore and cleanup.

Editor journals retain raw forms, undo/redo and version checks outside saved-state Bundles. Successful saves use request-bound receipts, preventing duplicate replay or overwriting a later edit. Missing-parent work has an explicit copy-rescue path. Generated sheets and optional AI keep private image references alive until save/discard.

Imported scripts cannot execute. Ordinary readers block remote resources. Optional AI requires a reviewed, explicit request and never silently traverses the library, uploads binary media or retries interrupted work.

## Verification boundaries

The [acceptance matrix](ACCEPTANCE_1_4.md) covers the complete implementation inventory. JVM tests cover rules; Android tests cover storage, migration, permissions, media and critical UI; exact signed/minified probes cover packaging and platform boundaries. Independent Anki verifies interoperability. Focused screenshots document actual rendered screens. Phone microphone quality, headset/OEM behavior and TalkBack need the [device checklist](PHONE_TEST_1_4.md).
