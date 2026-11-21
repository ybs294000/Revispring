# Version 1.0 product specification

## Scope

Subjects and optional chapters; quiz and question authoring; single choice, multiple choice and true/false; configurable positive/negative marking with overrides; optional hints and penalties; total and question timers; question and option shuffling; immediate and delayed feedback; persistent resumable attempts, history, answer review and retry incorrect; revision due queue and four-rating spaced repetition; configurable local reminders and quiet hours; themes, defaults, daily review limit and data portability settings.

Versioned JSON full backups and quiz packs plus RFC4180 CSV question exchange. Imports validate before persistence, reject unsupported versions and conflicts without partial writes. IDs remain stable. No seeded user data without explicit demo action.

## Interaction and accessibility

Study content takes priority: compact top controls, large readable question, full-width answer controls, bottom primary action. No dashboard hero competing with study content. Scrolling handles long content and enlarged system text. Support TalkBack, meaningful labels, 48dp targets, colour-independent correctness labels, keyboard back navigation, empty states, confirmation before deletion and actionable errors.

## Acceptance

Engine algorithms have boundary tests. Database transactions and process-recreation persistence have instrumented coverage. Build, lint and critical end-to-end UI flow must pass. A debug APK and release candidate AAB must be generated; publication requires user-managed signing and Play listing/review. Four days is a target, not a guarantee of store availability.

Deferred: flashcards, notes, free-response Q&A, study-session/Pomodoro tracking, reflections, AI, sync and gamification.
