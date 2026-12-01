# Study workspace foundation

Historical1.1 scope and implementation boundaries. Current implementation and artifact acceptance are documented in PRODUCT_SPEC.md and RELEASE_1_4.md.

## Version1.1 scope

- Flashcard decks and card authoring, reveal/hints, due reviews and free practice.
- Markdown notes with reading/editing, search, optional chapters and Markdown portability.
- Q&A collections with typed recall, model answers, optional auditable keyword guidance and self-rating.
- Editable revision sheets, including explicit local generation from selected subject content.
- Focus/break and open-ended study sessions, pause/resume/history, accurate local-day focus totals and durable interruption handling.
- Optional post-session reflections and next-day plans with editable/checkable tasks and suggestions from due work.
- Unified revision queue, reminders, per-content scheduling toggles, shared daily limits, settings and versioned full backups.
- Explicit Room schema1→2 migration preserving every original quiz/attempt and accepting v1 JSON backups.
- Engine boundary tests, Room migration/transaction tests, Compose critical flows, physical-input smoke and release packaging.

No backend, auth, AI provider integration, paid services, ads, analytics or speech permissions. Existing quiz behavior and historical snapshots must remain compatible. Study content takes priority over navigation and administrative controls.

## Implementation decisions

Use strongly typed serializable domain models for decks/cards, notes/sheets, Q&A banks, review state/events, interval-based sessions and daily plans. Reuse the existing deterministic revision algorithm through a typed adapter. Free practice records history without changing due dates or consuming the scheduled-review allowance. Keyword checks are guidance, never a claim of semantic understanding.

Use additive Room tables and register an explicit migration; test against the exported v1 schema. V2 JSON includes every new record and preserves historical snapshots. V1 imports are validated and upgraded in memory. No destructive fallback.

Local Markdown is rendered as native text with headings/lists/emphasis; embedded HTML remains text and is never executed. Generated sheets are editable snapshots of selected local sources.

Sessions persist completed intervals plus the current running interval. Only one unfinished timer is allowed. Timed sessions finish at their persisted deadline; breaks do not count as focus time. Daily totals split intervals at local midnight, including DST boundaries.

## Status

Completed as candidate 1.1.0. All required second-phase modules are implemented. Verification passed: 47 JVM tests; 40 Android tests on each of API26, API35 and API37; lint/builds; actual 1.0→1.1 upgrade; minified release physical-input quiz, flashcard and focus-session smoke on API26/API37. API37 smoke used dark mode and 130% text. See PHASE_TWO_DELIVERY.md and VERIFICATION.md. Phone acceptance and publication remain separate gates.
