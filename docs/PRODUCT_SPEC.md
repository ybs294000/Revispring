# StudyApp product specification

## Scope

Subjects and optional chapters; quiz and question authoring; single choice, multiple choice and true/false; configurable positive/negative marking with overrides; optional hints and penalties; total and question timers; question and option shuffling; immediate and delayed feedback; persistent resumable attempts, history, answer review and retry incorrect; revision due queue and four-rating spaced repetition; configurable local reminders and quiet hours; themes, defaults, daily review limit and data portability settings.

Versioned JSON full backups and quiz packs plus RFC4180 CSV question exchange. Imports validate before persistence, reject unsupported versions and conflicts without partial writes. IDs remain stable. No seeded user data without explicit demo action.

## Interaction and accessibility

Study content takes priority: compact top controls, large readable question, full-width answer controls, bottom primary action. No dashboard hero competing with study content. Scrolling handles long content and enlarged system text. Support TalkBack, meaningful labels, 48dp targets, colour-independent correctness labels, keyboard back navigation, empty states, confirmation before deletion and actionable errors.

## Acceptance

Engine algorithms have boundary tests. Database transactions and process-recreation persistence have instrumented coverage. Build, lint and critical end-to-end UI flow must pass. A debug APK and release candidate AAB must be generated; publication requires user-managed signing and Play listing/review. Four days is a target, not a guarantee of store availability.

## Authorized second phase (1.1 candidate)

Flashcards and typed Q&A recall; Markdown notes and editable revision sheets; shared due queue with independent scheduling switches; free practice and immutable review history; focus/break/stopwatch tracking with pause/resume; optional reflections and atomic next-day task creation; daily plans with explicit suggestions and completion; plan-aware reminders; full v2 backups and v1 compatibility; CSV flashcards and Markdown notes.

Q&A keyword coverage is guidance and does not award objective quiz points. Generated revision sheets collect chosen local source text; they do not summarize with AI. In phase two, timers persisted elapsed intervals across restarts; the third round adds the completion alerts described below. Native Markdown is a subset; LaTeX, wiki links, embedded images and rich HTML are outside this phase.

Deferred: AI, sync, voice recall, gamification, cross-platform support, StudyDesk-format migration and richer Markdown/LaTeX rendering. No assumption of feature parity with StudyDesk.

## Authorized third round (1.2 candidate)

Release hardening of the existing workspace and explicit user-requested timer-completion notifications. Optional focus/break alerts use persistent background work, separate settings/channel, permission and quiet-hour checks, at-most-once posting attempts and tap-to-session navigation. Pause/resume recalculates deadlines; manual early finishes and stopwatches do not alert. Precise native alarms are available when Android permits them, including user-granted Alarms & reminders access on newer versions. Inexact alarms and WorkManager recovery remain fallbacks; Android restrictions can delay delivery. See TIMER_NOTIFICATIONS.md.

JSON v3 carries timer completion/handled state and supports v1/v2 input. Restoring finished timers consumes pending historical alerts; unfinished timers keep their deadline. Cross-content ID validation, stale-review protection, import error handling, duplicate saves and interruption/large-text behavior have regression coverage. Phone acceptance and Play publication remain separate gates.

Release appearance: Revispring display name and original adaptive/themed book icon; Sky (white/light blue) and Forest palettes with system/light/dark appearance; compact navigation without repeated root branding. Settings includes an optional capability/permissions explanation page. Name research found no matching indexed study app; legal clearance and direct Play verification remain publication gates.

## Authorized expanded beta (1.3 candidate)

The phase-four/five scope supersedes earlier rich-content deferrals: offline KaTeX/mhchem rendering, local raster/plain SVG images with authoring and inspection, full/selected portable image bundles, common Obsidian/Notion Markdown ZIP patterns, common legacy/current Anki packages and explicit scheduling choices. Subjects and unit folders remain the organizing hierarchy. Scoped inclusion/pause and inherited adaptive/fixed/weekday recall have independent reminder timing, quiet hours, snoozing and durable digest deduplication.

The unlocked beta includes named exam presets, stale-safe bulk collection moves/deletes and optional verified automatic backups. A separately configured paid path is prepared, while beta/free builds exclude the Play SDK and cannot charge. Free core/manual backup/saved-content access remain protected. Storage cleanup uses coherent chunk roots and history-aware media reachability with persistent draft/import pins. Flashcard decks/CSV permit 10,000 cards within documented byte bounds. See PHASE_FOUR.md, PHASE_FIVE.md and VERIFICATION.md for actual acceptance status and compatibility limits.

For the preserved 1.3 release, audio playlists and BYOK AI remained outside implementation. Phase Six below supersedes those two deferrals. Hosting/sync, mandatory accounts, advertising, analytics SDKs and StudyDesk-format migration remain excluded.

## Phase Six — private 1.4 development

The full authorized inventory and requirement-by-requirement evidence are maintained in PHASE_SIX.md. Audio recording/import/playlists, advanced assessments/cards, PDF reading/annotations/printing, local analytics/exams, connected content/copies/Trash and note/Q&A journals have private implementation checkpoints; this does not declare the entire release complete. Question/card journals, remaining appearance/reading/navigation/widgets/calendar/onboarding/storage/goals improvements and final regression/artifact acceptance remain required.

Optional Groq BYOK generation/revision/explanations/advisory evaluation is off by default. Eligible adults provide their own key and review selected text before sending. A local study profile is opt-in per request, not inferred memory or automatic study-history upload. Keys stay outside library backups. No developer-owned/shared key, backend, automatic paid fallback or AI dependency for ordinary study is introduced. See BYOK_INTEGRATION.md for current test results and the pending live user-key check.
