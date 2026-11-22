# Architecture and decisions

## ADR 001: Native Android and two modules

Use :app for Compose UI, feature ViewModels, Room repositories, Hilt, DataStore and Android scheduling. Use :engine for serializable domain models, deterministic grading, quiz transitions, spaced repetition and portable formats. It must have no Android dependency. This boundary permits fast JVM tests and future feature extraction without a large initial module graph.

## ADR 002: Persistence and history

Room is the source of truth. Subjects and chapters are relational; quiz definitions and attempt snapshots use versioned serializable domain payloads in relational rows. Attempts retain their question, option and policy snapshots after edits or quiz deletion. Room transactions serialize attempt transitions and completion scheduling. Schema exports are committed; future upgrades require explicit tested migrations, never destructive fallback.

## ADR 003: Scoring

Store points as integer milli-points (1000 = one point). Exact-match multiple selection is default. Optional partial credit subtracts the fraction of incorrect options selected from the fraction of correct options selected, clamped to 0..1; an entirely wrong answer gets the wrong-answer penalty. Hints subtract once per answered question. Skipped questions receive zero. Final score may be clamped at zero by configuration. Round partial awards HALF_UP. Passing percentage uses earned/max points, clamped 0..100.

## ADR 004: Timing

Persist absolute deadlines; backgrounding/process recreation never grants a new timer. Total examination deadline is authoritative. Per-question time starts at first visit and continues while navigating elsewhere. Expired answers freeze; expired total time finishes the attempt. Device clock changes are outside exam-security scope in this offline personal study app.

## ADR 005: Revision and reminders

A transparent four-rating interval scheduler is versioned independently of quiz scoring. No claim of clinical or algorithmic superiority. Failed quiz questions become due sooner; manual reviews update persistent scheduling and review logs. Reminders use local WorkManager scheduling (inexact, no exact-alarm permission), obey preferences and quiet hours and re-evaluate timezone at delivery. Android can delay background delivery.

## ADR 006: Privacy and release scope

No network permission, backend, auth, ads or analytics. Platform cloud backup disabled; explicit Storage Access Framework JSON exports provide portability. The original v1.0 candidate contained quizzes; the authorized second phase adds the local study workspace. AI and microphone integrations remain excluded. Existing StudyDesk is a read-only product reference, not an inherited implementation.

## Package map

- `engine`: serializable domain models, grading, quiz state transitions, revision scheduler/planner, reminder policy and portable formats.
- `features/library/ui`: subjects and chapters.
- `features/quiz/ui`: question authoring, configuration, sessions and result review.
- `features/revision/ui`: due-question review.
- `features/history/ui`: persistent attempt history.
- `features/settings/ui`: preferences and backup controls.
- `features/app`: shared application ViewModel and navigation host.
- `data`: Room records/DAO/database, transactional repository and DataStore preferences.
- `core`: Hilt bindings, theme, Android reminder integration and shared UI controls.

Daily limits and due-queue eligibility are computed outside Compose. Repository transactions enforce the daily manual-review limit; quiz completion logs do not consume that limit. Reminder eligibility is pure logic; WorkManager and Android permission/notification access remain platform adapters.

## ADR 007: Freeze calculated results

Completion stores a grading-version identifier, per-question grade snapshots and the aggregate result alongside question/configuration/answer snapshots. Historical UI reads the stored grades. Import validates version-1 snapshots against version-1 rules; future grading changes must introduce a new version and preserve older semantics. Timeouts use the same completion path. Repeated completion cannot duplicate revision updates or review logs.

## ADR 008: Session layout and input verification

Session footer height stays constant across questions. Early submission is available in the question overview, keeping the main study area free of an extra action row. Accessibility semantics test navigation after activity recreation; separate ADB coordinate-tap smoke tests exercise physical input and database-backed restoration after process death. No screenshot matching is used to test grading or persistence.

## ADR 009: Isolate developer data

Debug builds append `.debug` to the application ID and `-dev` to the version name. Release builds retain the provisional publication ID. Instrumented fixtures operate on the separate developer sandbox, so testing does not overwrite an installed release candidate. Namespace and Kotlin package names remain stable. Verify per-device executed test counts because a runner installation failure can otherwise be hidden by an overall Gradle success result.

## ADR 010: Typed learning content and additive migration

Schema 2 adds decks, notes, Q&A banks, learning states/events, study sessions and daily plans. Definitions use typed serializable payloads in indexed relational rows; subject foreign keys cascade definitions. Explicit schema1→2 SQL preserves existing tables and payloads. Exported Room schemas and migration tests protect this boundary. Chapter deletion detaches new content. Historical events and session subject names remain snapshots after source deletion.

ContentRepository handles transactions; ContentStorage composes database flows. Portability v2 carries every record, accepts validated v1 backups and rejects conflicting stable IDs atomically. DataStore preferences are restored only on explicit choice. File access stays behind Android ContentResolver; a debug-only FileProvider supplies real content URIs to integration tests and is absent from release builds.

## ADR 011: One revision allowance

LearningScheduler adapts the existing transparent interval algorithm; this is not FSRS. Quiz manual reviews and scheduled learning events share the same local-day allowance. Practice and reading logs are historical events without nextDueAt, leave scheduling unchanged and do not consume that allowance. Master/per-kind switches pause eligibility without deleting progress. Content edits reset affected schedules; collection renames do not. An action ID makes repeated learning ratings idempotent.

## ADR 012: Sessions, reflections and plans

Persist closed focus intervals plus an optional running interval. Only one unfinished session is allowed. Timed sessions finish at their saved deadline; pause gaps and breaks never count as focus. Local-day totals split at midnight/DST and union imported overlapping intervals to avoid double counting. No foreground service or exact alarm is needed for elapsed-time reconstruction; timer completion does not promise a background alarm.

Reflection plus next-step task creation is one transaction with a deterministic task ID. Daily plans have bounded editable tasks and notes. Suggestions carry unfinished prior tasks and enabled due work under a minute budget; they require explicit application. Reminder delivery considers enabled due work and unfinished active-subject/general plan tasks, subject to permissions and quiet hours.

## ADR 013: Safe text and legacy reference

Render a bounded native Markdown subset. HTML remains plain text; there is no WebView, script execution or external fetching. Q&A uses normalized whole-word/phrase keyword guidance, preserves Unicode combining marks, and leaves final self-rating to the learner. Generated sheets are editable local snapshots with source identifiers.

StudyDesk commit 262af8b is a product reference. Its Flutter implementation, provider integrations and formats are not inherited. See STUDYDESK_REFERENCE.md for scope and compatibility differences.

Additional features: `features/learning/ui`, `features/notes/ui`, `features/study/ui`, `features/planning/ui`; pure models/algorithms stay in `engine`.
