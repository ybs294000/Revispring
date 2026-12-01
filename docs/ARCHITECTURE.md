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

The original offline release scope excluded network permission, AI and microphone integrations; the preserved 1.3 APK retains its offline/no-network boundary. Phase Six supersedes the AI/microphone exclusions with explicit recording and optional user-key AI (ADR035 and ADR046). No backend, mandatory account, ads or analytics are introduced. Platform cloud backup remains disabled; explicit Storage Access Framework exports provide portability. Existing StudyDesk is a read-only product reference, not an inherited implementation.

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

Persist closed focus intervals plus an optional running interval. Only one unfinished session is allowed. Timed sessions finish at their saved deadline; pause gaps and breaks never count as focus. Local-day totals split at midnight/DST and union imported overlapping intervals to avoid double counting. No foreground service or exact alarm is needed for elapsed-time reconstruction. ADR015 adds separate background completion notifications; it does not change interval accounting.

Reflection plus next-step task creation is one transaction with a deterministic task ID. Daily plans have bounded editable tasks and notes. Suggestions carry unfinished prior tasks and enabled due work under a minute budget; they require explicit application. Reminder delivery considers enabled due work and unfinished active-subject/general plan tasks, subject to permissions and quiet hours.

## ADR 013: Safe text and legacy reference

This phase-two native-only rendering decision is superseded for rich fields by ADR019/021; plain text retains a native fast path.

Render a bounded native Markdown subset. HTML remains plain text; there is no WebView, script execution or external fetching. Q&A uses normalized whole-word/phrase keyword guidance, preserves Unicode combining marks, and leaves final self-rating to the learner. Generated sheets are editable local snapshots with source identifiers.

StudyDesk commit 262af8b is a product reference. Its Flutter implementation, provider integrations and formats are not inherited. See STUDYDESK_REFERENCE.md for scope and compatibility differences.

Additional features: `features/learning/ui`, `features/notes/ui`, `features/study/ui`, `features/planning/ui`; pure models/algorithms stay in `engine`.

## ADR 014: Review consistency across edits

Quiz saves validate a candidate full library against the same ID/reference rules as imports and learning content. Empty note drafts reserve their IDs. Unchanged question/option reorder/collection rename preserves progress; changed quiz content resets only its affected review state. Old attempts keep their grade snapshots but do not reschedule edited questions or overwrite newer manual progress.

Review actions carry expected content/scheduling state and an action ID. Repository transactions reject stale screens, honor current preferences/archived subjects/shared quota, and make repeated action IDs idempotent. Completed attempt records cannot be mutated through the repository.

## ADR 015: Durable timer alert claims

Native AlarmManager alarms are the primary timer delivery path, using precise alarms when permitted and an inexact fallback otherwise. A unique WorkManager request per session/deadline provides recovery. The pure engine owns deadlines and eligibility. Room persists automatic completion and an at-most-once claim in existing session payloads. Android posting, channels, permission checks, bounded broadcast handling and notification intents stay in core adapters. No SQL schema change is required; JSON format v3 explicitly versions the new fields and imports versions 1/2.

The alarm receiver and recovery worker share a handled-state claim that prevents duplicate/replayed alerts, with the documented crash-between-claim-and-post tradeoff. See TIMER_NOTIFICATIONS.md and its official Android scheduling reference.

## ADR 016: Interruption and accessibility hardening

Long operations maintain a counted busy state; cancellation propagates in user operations. Import previews clear stale candidates before parsing and only publish the latest request. UTF-8 BOM input is accepted without weakening malformed UTF-8 rejection. Save/discard confirmations survive recreation; toolbar Back dispatches through screen handlers so unsaved reflections are protected. History and rating chips wrap at large font sizes, following [Android accessibility guidance](https://developer.android.com/codelabs/jetpack-compose-accessibility). Regression tests cover 200% text and landscape draft restoration.

## ADR 017: Launcher identity

Use an original code-drawn open-book icon, separate adaptive layers for Android launcher masks and a monochrome layer on API33+. Keep branding outside content reading space. The original temporary StudyApp name is superseded by Revispring in ADR018; no mascot, external artwork or network feature is required. See BRANDING.md.

## ADR 018: Appearance and optional capabilities

Separate the serializable Sky/Forest palette from system/light/dark appearance. Missing palette fields in older preferences/backups default to Sky; both choices round-trip with the library. Preserve the technical application ID and versioned StudyApp interchange identity while adopting the Revispring display name, so test updates and old backups keep working.

Root pages rely on bottom navigation without a repeated name toolbar. Nested pages retain compact Back/Save & exit navigation. The optional permissions page explains notifications, precise alarms and scoped document-picker access, queries Android capability again on resume and requests permission only on a user action. It does not gate ordinary study or silently enable reminder preferences.

At font scales >=1.5, replace the five-item root bar with a labelled bottom navigation menu. Preserve all five destinations, full system text scaling and readable menu items instead of truncating labels or limiting font scaling. The 200% regression flow opens History through this menu. Note saves clear editor focus before navigating, and list tests explicitly scroll to newly saved lazy rows.


## ADR 019: Rich content and independent Anki tooling

Keep Markdown/math delimiter scanning, HTML sanitization, declarative Anki template/cloze transformation and bounded protocol metadata in the JVM engine. CommonMark and jsoup handle parsing; KaTeX/mhchem assets are vendored for offline rendering with the MIT licence. Android owns the restricted renderer, private media files, archive/SQLite I/O and SAF. Never execute imported scripts or load remote content. Independent official Anki tooling generates synthetic compatibility fixtures; it is not shipped as a runtime dependency. See ANKI_COMPATIBILITY.md for the implemented subset and pending adapter work.

## ADR 020: Chunked payload storage, Room schema 3

Large serialized collections/snapshots can exceed Android's CursorWindow row limit. Keep existing row identities and relationships while storing payloads above 128 Ki characters as immutable SHA-256-addressed chunks. Rows contain a short reference; reads verify contiguous chunks and the complete digest. Small records retain inline JSON. Repository writes put chunks and owner rows in the same Room transaction. Historical snapshots use the same storage path and retain their content independently of source edits/deletion.

Migration 2→3 selects only identifiers/lengths and bounded SQLite substrings of large legacy rows, preventing a pre-migration CursorWindow failure. Unicode boundaries are preserved; re-saving a migrated payload reuses its existing chunk layout. Preserve migration 1→2, schema exports and all pre-existing content. Corrupt/missing chunks fail visibly rather than yielding truncated content. Full/portable exports reconstruct the original JSON, never expose internal storage references.

Unreferenced immutable chunks currently remain in the database so concurrent readers cannot lose a previously observed reference. A coherent maintenance/reclamation pass remains required before rich-content release; do not delete old chunks opportunistically during a save. This is an explicit implementation item, not the production retention strategy.


## ADR 021: Restricted offline rich rendering

Plain content uses native Compose text. Mathematical and rich fields use bounded, sanitized documents served from opaque local HTTPS addresses through a strict resource allowlist. Vendored KaTeX/mhchem runs application code only; CSP forbids imported executable HTML and remote resources. File/content URLs and navigation are blocked. The narrow token-checked bridge reports layout readiness and height only. Preserve original source on failure and MathML for accessible formula output. Editor previews and historical snapshots share the renderer. Full-document measurement handles collapsed margins; long content opens a dedicated reader. The separate image adapter now serves verified private raster images; attachment authoring and native inspection/zoom are now implemented (ADR024).

## ADR 022: Versioned bundles and immutable media publication

Keep native bundle versioning separate from the existing StudyPack JSON schema. The ZIP manifest binds library bytes and content-addressed media, including historical references. The JVM engine owns bounded validation/checksums; Android verifies image decoding, SAF I/O and private publication. Preview remains transient and cancellable, publishes no media and checks conflicts. Confirmation publishes media before the Room transaction and repeats database conflict checks. A failed transaction can leave unreferenced immutable files, never new committed references to unpublished files. Reclamation must account for history and staging. Optional DataStore preference restoration follows the data transaction and is explicitly not cross-store atomic. See NATIVE_BUNDLE_FORMAT.md for limits, current coverage and remaining work.

## ADR 023: External Markdown planning and native note links

Keep external Markdown path resolution and rewriting in the JVM engine. CommonMark source spans preserve surrounding authored content; code, escaped embeds and maths are excluded from rewriting. Archive keys are the only lookup authority. Stable subject/path identities and explicit folder mapping preserve grouping without creating a second folder tree. Android validates raster bytes and owns staging, preview and publication through the shared StudyImportCandidate interface. Warn about missing/unsupported constructs rather than executing plugins or silently claiming full Obsidian/Notion parity. Permit only validated `note:` anchors through the sanitizer; Android dispatches them to existing local notes while keeping the WebView pinned and every other navigation blocked. See MARKDOWN_IMPORT.md.


## ADR 024: Image authoring and native inspection

Attach images through the scoped document picker, validate and copy bytes privately, then append a content-addressed Markdown reference to the current editor state. Save the target/description/pending URI across recreation; use composition-owned cancellation and the shared busy state. Preserve meaningful descriptions without interpreting their punctuation as Markdown or maths. Return sanitized HTML and image descriptions in one formatting pass.

Use a script-free, pinned local image document with native WebView zoom/pan and labelled controls. Generate explicit CSS viewport dimensions only after the native view has a positive measured size: relative viewport constraints produced a decoded but zero-height image during emulator verification. Clip both the Compose frame and native view bounds; [AndroidView documentation](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/viewinterop/AndroidView.android.kt) specifies that the hosted view is not clipped automatically. Respect safe drawing/cutouts and theme-appropriate system-bar icon contrast. Readiness requires a current-document visual-state callback. Density-aware zoom resets to fit after recreation.

Keep verified media immutable. Validated bytes whose digest matches a damaged object's identity may repair its files/sidecar, including during backup restore; verify metadata against decoded dimensions. Recovery changes no study IDs or historical references. See IMAGE_AUTHORING.md and MEDIA_AND_ARCHIVES.md.


## ADR 025: Selected portable exports and sharing privacy

Keep scope selection in the JVM engine. Explicit subject/chapter/collection sets form a union and fail if any requested identity is missing; an empty selection never means a full backup. Include only selected current collections and required parent labels, preserving all IDs. Do not follow external note links into unrelated private content. Include all content categories within selected containers, independent of UI filters.

Progress/history is opt-in. Match attempts to selected quizzes and learning snapshots to selected sources, retaining deleted-item content/media in those snapshots. Personal preferences, plans and focus-session reflections are excluded even with history enabled. Full-library backups remain the complete recovery path. Keep the existing version-1 bundle format, preview/conflict validation and verified media adapter. Freeze scope/history in saved picker state; reconstruct a coherent repository snapshot and validate before opening the destination. See NATIVE_BUNDLE_FORMAT.md for historical attribution limits.


## ADR 026: Plain SVG validation and immutable originals

Use a pure SAX validator for a bounded inert SVG subset, without adding a graphics SDK or converting vector originals into raster bytes. Disable external entities, reject DTD/processing instructions, allowlist drawing markup/styles and bound references/depth/coordinates. Preserve exact UTF-8 bytes under their SHA-256 identity. Read verification repeats subset/dimension checks as well as digest verification. Android serves SVG only as pinned image resources; it never inserts imported vector markup inline into the trusted renderer document. Existing image authoring/zoom, native/Markdown bundles and damaged-object repair use the shared media adapter. Unsupported editor extensions are explicit errors/warnings, not silent conversions. See SVG_SUPPORT.md and VERIFICATION.md.


## ADR 027: Shared Anki provenance and format 4

Normalize original import metadata into one immutable source archive per import rather than copying all notes/models into every deck. Room schema 4 adds only the archive table; its payload uses the existing verified chunk adapter. JSON format 4 carries archives and optional native deck/card origins while retaining validated v1–3 input. Keep original scheduler fields separate from native learning history. Hashes allow an eventual exporter to detect edited native content. Do not infer ownership or activate original scripts from this metadata.

Full-library backups retain originals and all referenced source media. Sharing selected current collections omits hidden original fields and origins, retaining current native IDs/content and explicitly requested native review snapshots. Complete original-source recovery requires a full backup. Source deletion retains current review snapshots; coherent archive/chunk/media maintenance remains required. Decode observed large payloads upstream of flowOn(Dispatchers.Default), leaving UI consumers with materialized values.


## ADR 028: bounded APKG adapters and independent compatibility checks

Native Android SQLite and archive adapters handle Anki I/O; declarative model/template/HTML transformations and progress mapping remain in the engine. Preview validates complete staged inputs, image checksums and the proposed native graph before publication. Original common Anki metadata is provenance, never executable HTML or an assertion of native FSRS parity. Imported HTML is kept distinct from authored Markdown; code/attributes stay literal, mathematical text is protected before parsing and unsupported media/styles are surfaced.

For export, use a generated schema-11 interchange database in either legacy v1 or current v3 compressed transport. Independent Anki 26.9.4 accepted newly constructed probe databases in v1/v2/v3; actual Android output must also be independently imported. Preserve unchanged common note types and GUIDs; edited native cards become Basic notes so an edit to one generated card cannot unexpectedly modify sibling cards from the same original note. Export original fields only with an explicit sharing disclosure. Native review progress is opt-in and maps common review fields; original raw source scheduling, FSRS state and review logs are not fabricated. Stage the complete export before opening its chosen destination. Android/SAF writing and engine mapping tests are separate acceptance boundaries; compile success alone does not establish interoperability.


## ADR 029: layered recall, preserved adaptive state and coherent Room snapshots

Store recall policies and exam presets in new Room schema5 tables through additive migration4→5; serialize them in JSON format5 while retaining older input. Scope references are typed and checked against the complete proposed graph. Null fields inherit, inclusion can override exclusion, and pause/global/type/archive suppression remains a hard gate. Calendar recurrence determines effective eligibility and next-review history without overwriting stored adaptive intervals. Again retains its short retry. Queue filters and repository grading guards share the engine context, so a hidden/paused item cannot be graded by a stale screen. Deleted scopes are pruned in the content transaction, while moves retain identity/progress and historical snapshots.

Replace independently combined raw-row flows with an invalidation-triggered snapshot materialized inside one Room transaction and dispatched off the UI thread. A collector receives decoded immutable content rather than rows whose chunk references might become obsolete before decoding. This is a prerequisite for coherent chunk reclamation; reclamation itself is still pending. Cache the derived learning catalog per immutable snapshot to avoid recreating it for each UI read. Notification claims are separate non-exported rows and do not trigger full-library UI decoding.

Scoped recall stores explicit overrides and derives effective behavior through the engine; verification status belongs in VERIFICATION.md.


## ADR 030: independent reminder slots, durable digests and retained pause intent

Compute review eligibility and notification timing separately. Fixed/weekdays use local calendar dates while adaptive progress stays stored; short relearning retries stay available. Notification slots obey inherited local times/quiet hours, with durable per-item/day claims and digest throttling (30minutes,4 per day). Schedule the next meaningful background opportunity, including tomorrow after a daily limit and future study plans, rather than polling the whole library frequently. Re-evaluate current records/settings when work runs, and replan on content/policy changes, foreground permission refresh, boot and clock/zone changes. Use WorkManager's inexact delivery; the focus timer's optional precision access remains separate.

Consume claims atomically before posting to avoid duplicate concurrent workers. A posting failure/revocation can consume that delivery; no exact-delivery guarantee is implied. Claims are device-local and excluded from portable backups. Historical imports suppress same-day replay. Background data-reader failures retry without clearing saved records.

Persistent Anki card pauses replace the old absence-of-schedule convention. Upgrades preserve original archive bytes and existing native schedules, adding pauses only for unscheduled suspended/buried originals. Progress export carries suspension; fresh export starts fresh. Fixed/weekday recurrence remains a native policy and is explicitly not represented as ongoing Anki scheduling.


## ADR 031: stale-safe collection batches and journalled verified backups

Capture typed content fingerprints at confirmation and verify them against one current Room snapshot inside the batch transaction. Move only current definition rows, retaining identifiers, adaptive progress, history and item overrides; destination inheritance is derived. Deletion removes current content/schedules and prunes current policies while historical snapshots remain. Preset edits use the same expected-object discipline; attempts receive a configuration snapshot.

Automatic backups use a separate device-local control DataStore and a small document boundary, with production SAF grants. Stage a complete portable bundle, create one owned document, journal its URI, write and read the bundle back with media/manifest checks, then record verified ownership before retention. Prune only exact journalled older verified URIs, never directory patterns/enumeration. Failed deletions stay tracked for retry. New failures clean only their own incomplete output; previous verified backups remain. Folder changes do not prune the previous folder. A periodic WorkManager job and explicit run share one mutex. Folder grants/control journals are not portable study settings. Manual full recovery remains free.

## ADR 032 — Guarded client-only purchase preparation

The default distribution excludes the Play Billing SDK. An optional store adapter is isolated in a separately selected Kotlin source directory. Its signed-state checks, no-backup Keystore cache, full-query revocation and WorkManager retry policies are independent from study data and portable packs. Synthetic policy tests do not establish live store behavior or server-side verification guarantees. See PLAY_BILLING.md.

## ADR 033 — Coherent reclamation and persistent media leases

Maintenance validates one Room snapshot and finds chunk roots across all current/history payload tables in that same transaction. Media reachability includes history and retained original Anki assets. New image publication journals per-editor/import ownership before rename; saved-instance owner IDs survive recreation and release after save/discard. A shared storage lock spans publication, export and reclaim across adapters. Legacy/unknown/abandoned pins remain protected rather than guessing a draft lifetime. See STORAGE_MAINTENANCE.md. Native benchmarks and regression remain mandatory before calling the release accepted.


## ADR 034 — Versioned extension graph and verified binary attachments

Use an additive Room 5→6 workspace_state row for the initial exam/audio/attachment graph, backed by the existing checksummed chunk storage. Include it in coherent snapshot invalidation and chunk reachability. Validate references and global collection identifiers against the complete proposed graph before transactions publish changes. Expected-object checks protect exam and authoring edits; transport-only updates merge into current rows.

JSON format6 carries the extension metadata and accepts earlier published formats. Binary-bundle version2 adds exact attachment descriptors and bytes; version1 remains readable. Preserve archive byte/entry limits, manifest set equality, hash checks, native audio/PDF inspection and atomic database publication. Content-addressed private file paths are independent of user display names. Plain JSON cannot carry original binary files; portable ZIP is the complete media backup.

## ADR 035 — Native background audio and recoverable capture

Use Media3 local playback through MediaSessionService, with an atomic transport checkpoint and independently merged note positions. No startup auto-play. Resolve controller IDs through the current database and verified private assets, ignoring supplied URIs/metadata; allow same-UID and system-trusted connections, restrict external queue changes. Coalesce pending per-track position updates without losing completion/reset information when a track changes.

Recording is an explicit microphone permission action in a separate foreground microphone service. Keep a draft descriptor/file until the audio container is finalized, native inspection succeeds and the Room note commit completes. Recovery recognizes an already-committed immutable asset instead of creating a duplicate. Keep failed/unfinalized drafts for explicit recovery/discard, and prevent concurrent discard during capture/recovery. Emulator fixture tests validate boundaries and persistence, not physical microphone quality. See AUDIO_STUDY.md.


## ADR 036 — Version-two assessment and append-only descriptive reviews

Keep the version-one choice calculation unchanged. New objective types use exact bounded decimals or stable-ID slot/position comparisons, with explicit partial-credit rounding and the same marking/hint rules. Keep definitions, typed answers, contexts and grade/result snapshots in the JVM engine; Android only authors, persists and presents them. CSV automatically extends to a version2 extras column while retaining old version1 input/output for unchanged questions.

A written answer without a self score is pending, not an objective failure or a pass. Timed completion preserves that state. Immediate practice may self-assess after revealing feedback; later reviews append sequenced records in the versioned workspace. Original completed attempts remain immutable. Derived results, retries and review scheduling use explicit assessment history, while objective accuracy excludes descriptive self marks. Subject/source deletion retains historical definitions and appended records.

Typed UI edits enter a timestamped, sequenced buffer and are coalesced during typing. Flush before actions/timer processing; acknowledge only the persisted revision. A save error blocks a deliberate transition instead of silently submitting old text. Authoring uses expected-definition checks against the latest quiz so independent edits are preserved. See ASSESSMENT_POLICY.md and the native regression evidence before treating this development stage as release accepted.

### ADR 037 — Immutable audio-card excerpts and a separate library checkpoint (2026-11-27)

Store original asset identity plus bounded start/end and a display label in each card/review snapshot. Resolve the internal cue ID from current content or immutable history, verify private bytes and reconstruct the Media3 clip server-side; controller URI and clipping metadata are ignored. Native reversed variants swap audio faces. Do not transcode for ordinary playback.

Preserve the user's audio-note queue separately while the player temporarily owns a card cue. Hold transport checkpoint writes during cue playback so late service events cannot replace the saved library queue. Resume notes only through an explicit action. A disposed card reader pauses its own cue, and opening/revealing content never starts audio by itself.

Selected ZIP bundles include whole original assets referenced by current cards and opted-in history, even when the original audio note is absent. Explain that excerpt bounds do not redact exported recordings. JSON/CSV v2 retain definitions but no binary bytes; native audio cues are explicitly reported as omitted from Anki export. Format6 remains private and backward-readable older formats retain their defaults. See AUDIO_STUDY.md and the checkpoint verification records; final minified/media acceptance remains required.

### ADR 038 — Native image masks and bounded editor state (2026-11-27)

Store normalized integer bounds (0–10,000), stable ordinals, answer descriptions, original image identity/description and generated PNG identities. Native masks cover one region per derived card and never modify the original. Android creates bounded static raster faces on a worker thread, streams temporary PNGs into existing leased image storage and reuses valid images when only answer text changes. A geometry digest invalidates stale masks; cancellation cannot partially publish a deck. SVG remains supported by ordinary cards but is explicitly rejected as an occlusion source; animated raster inputs use their first frame for the covered face.

Native ZIP/CSV/JSON retain authoring metadata; ZIP carries all original/derived images needed by an authored group, including currently absent variants, plus historical faces. Garbage collection follows those references. Anki receives rendered Basic image notes and an explicit metadata-flattening warning. User answer descriptions are shown on the answer face; hidden answers are absent from front alt text.

Editor stale-write guards store an order-independent SHA256 of the expected group instead of serializing every generated card through Android saved-state Binder. The repository compares that version inside its transaction and preserves unrelated edits. Legacy imported Basic editing keeps its provenance when appropriate. In-flight editor saves consume Back until they finish, avoiding a late completion callback popping a second screen. This does not replace the remaining shared draft/trash/undo work. See the associated native test record before claiming acceptance.


### ADR 039 — Immutable PDF originals, sidecar annotations and portable excerpts (2026-11-27)

Reuse verified private binary attachment storage for PDF originals; retain last page, bookmarks, normalized highlights and notes as workspace sidecars. Additive format6 workspace fields require no new SQL migration. Native bundles include originals and sidecars; original PDF export explicitly excludes Revispring annotations. Render/crop on workers with bounded bitmap sizes, close native PDF descriptors and preserve original bytes. Persist page checkpoints through one coalescing writer and flush it before full exports.

Selection-to-note/card creation is transactional and idempotent by action identity, checks current source location, retains unit/source-page citations and uses existing recall scheduling. Internal document links accept only validated IDs and bounded pages; arbitrary navigation remains blocked. Native text geometry varies by provider: use bounded line-search geometry on API35+, disclose line-level selection, require editable review and retain cropped/manual fallback on older/scanned/unusual pages. Delayed extraction checks page, serialized selection and prior excerpt before replacing text. Never equate a whole-page native text block with an accurate selected passage. Shared trash/recovery and printable study export remain separate required work.


### ADR 040 — Bounded offline print snapshots and explicit owner disposal (2026-11-27)

Build immutable worksheets from selected current definitions on workers, with at most 100 items/200,000 source characters and separately controlled model answers and hints. Preserve supported maths/images through the existing sanitized offline renderer, force white-paper styling and unwrap interactive links. Print exports are not recovery bundles; audio is explicitly omitted. Avoid another document-rendering dependency.

Wait for bundled rendering, fonts, images and visual readiness before handing a single adapter to Android PrintManager. Keep the preview alive while printing; ignore rapid repeat starts and disable dismissal until framework finish. On actual owner disposal, cancel pending layout/write signals, finish the delegate idempotently and close the rendering view; late calls receive cancellation. Activity destruction does not guarantee onFinish, so it cannot be the sole resource-release mechanism. These interrupted jobs are cancelled rather than promised to continue through recreation.

Pin at most 200 verified unique images/64 MiB/50 million original pixels while the preview or print adapter owns them. Release on owner closure. A process-local registry prevents startup recovery from releasing live jobs; only recognized orphan print-job pins are removed, leaving drafts/import pins intact. Recovery itself deletes no image bytes. Actual framework Save as PDF output is reopened and inspected by native tests; fake callbacks or screenshots alone do not establish output correctness. See PRINTING.md for practical limits and verification.


### ADR 041 — Typed content metadata and an ephemeral offline index (2026-11-28)

Use kind/ID references so subject IDs and content IDs cannot alias. Notes keep their canonical authored tags; other definitions use additive workspace metadata. Parent tags inherit into search without copying them into every child. Compare expected direct tags, favourite/pin state and relationship versions inside Room transactions; preserve learning schedules, history and unrelated metadata writes.

Build text search and related-content/map projections on workers. Bound item, character, edge and result counts; reject oversized scopes explicitly and permit narrower subject/chapter searches. Strip personal recency/shortcuts and irrelevant study-history changes from index invalidation. Search sanitized rendered text, including answers and sidecars, rather than scripts/code links or binary audio/PDF transcription. Archived content stays hidden by default. The map is optional and bounded, with labelled list alternatives and a large-text fallback.

Full backups retain personal metadata; selected sharing keeps authored tags and links only when their endpoints are included. CSV/Markdown/Anki omission notices direct users to native JSON/ZIP. Original Anki provenance tags stay preserved separately; they are not yet unified editable tags. Missing-source pointers stay portable for recovery, while an explicit reviewed cleanup removes only shortcut pointers still absent at transaction time. Do not put potentially thousands of cleanup references in Android saved-state Binder; a recreated confirmation closes safely.

Folder navigation carries chapter selection in its route so Organize and recent history follow the current folder, including switching back to All. Shared payload trash, restore, duplication, authoring undo and draft journaling remain required work; retained metadata alone is not content recovery. See KNOWLEDGE_WORKSPACE.md and the native verification record before making release claims.


### ADR 042 — Independent copy plans and durable UI completion (2026-11-28)

Copy only authored definitions with fresh structured identities, remapped correct answers/passages, active native variants and supported immutable assets. Preserve original histories and make new schedules through existing save logic. Copy direct tags and internal relationships, exclude personal progress/shortcuts/overrides, and disclose Anki provenance flattening and unchanged external link targets. Compare a small source hash inside the write transaction instead of retaining large drafts in Binder state.

An operation UUID reserves the new root identity. Store a request-bound receipt with content/schedules/metadata in the same Room transaction, reject changed replays and never resurrect a removed result. The current UI observes the receipt to navigate; a callback owned by a destroyed activity is insufficient. Keep only the last 1,000 technical receipts in insertion order, independently of study history and device-clock order. Full backups retain them; selected sharing excludes them. Workspace defaults keep older JSON compatible. Verify late transaction rollback and real interruption/reopen paths before acceptance.


### ADR 043 — Bounded typed recovery snapshots (2026-11-28)

Represent each deletion with a typed, non-recursive payload and the exact removed kind/ID set. Store original parent context, child position, relevant schedules/recall policies and content fingerprints; keep historical attempts/events/logs outside payloads. Keep immutable binary descriptors and original Anki archives in their existing stores, reachable from Trash and full backups. Selected sharing creates a fresh workspace and excludes recovery records.

A pure engine validates capture, delete, restore and purge. Deletion validates a definition hash inside the transaction and checks the full portable JSON budget before committing. Trash holds at most 100 snapshots; it never silently expires or permanently deletes content. Restore rejects live identity conflicts and changed native authoring groups, preserves current parent names, and requires explicit recreation of permanently missing parents. Parents still in Trash must be restored first. Chapter recovery and playlist membership recovery compare post-delete fingerprints and report skipped newer changes; transport progress is preserved. Restoring a playlist may explicitly recreate missing audio dependencies with only their file/title/location, not old listening notes.

Room applies validated definition/schedule/policy differences and the workspace receipt together, without calling authoring saves that reset learning progress. Restore/purge operation IDs are replayable through bounded durable receipts. The recovery UI saves only IDs, hashes and small controls, and observes current persisted receipts after activity recreation. General editing undo and durable private authoring journals remain separate work; this decision does not claim they are implemented. See CONTENT_RECOVERY_PLAN.md and VERIFICATION.md for the current acceptance status.


ADR 043 addendum: source-screen delete dialogs must remain composed before source-unavailable early returns. Persist only target/operation IDs and preview hashes; use committed Trash records to finish in the current activity owner after recreation. Bulk actions retain their versioned confirmation, prevent duplicate submissions, freeze destinations while saving and clear current UI selection from committed collection state. No delete/bulk callback may navigate or clear state owned by a destroyed activity. Native writer-gate recreation tests and fresh Anki/occlusion bundle retention checks now cover these boundaries. General authoring journals/undo remain proposed in EDITOR_DRAFT_PLAN.md.


### ADR 044 — Verifiable text journals and private atomic draft storage (2026-11-28)

Use a separate versioned private envelope with typed editor/parent/target identities and frozen original source hashes. Exact UTF-16 patches carry before/after SHA256 guards; boundaries preserve complete code points, strict UTF-8 rejects incomplete surrogates, and full chains validate before file publication. Coalesce only within one field/time window; clear redo on new edits and discard only oldest undo steps when explicit budgets are reached, retaining current text and a dropped-history count.

Keep unfinished state outside StudyPack/Room/backups under noBackupFilesDir. A global store lock and whole-file compare-and-set tokens prevent stale writers, identity changes and discarded-record resurrection. Identical retries are idempotent. Platform AtomicFile cancellation restores the last acknowledged file; successful discard verifies all backing files are absent before image pins may be released. Never evict another draft for capacity or silently turn unreadable records into empty work. Explicit unreadable discard rechecks that a repaired readable file is not being removed.

The core/store are verified; editor integration is pending. Small Android saved-state IDs will address retained sessions/journals. Native tests currently simulate interrupted file state and reopen real files, without claiming actual editor-process recovery. Canonical Room save receipts, source conflicts and persistent draft media ownership remain required before the app exposes this feature. See EDITOR_DRAFT_PLAN.md.


### ADR 045 — Transactional editor saves and retained note sessions (2026-11-28)

Notes/sheets now use an application-scoped session per target, addressed by a small saved journal ID. The journal loads before editing begins. All user edits and undo/redo apply on Main; ordered IO writes use the private store's compare-and-set token and report their acknowledged revision separately from the live buffer. Periodic writes continue during typing rather than waiting indefinitely for a quiet debounce window. Lifecycle transitions request a flush. Keep/discard/save freeze the form and complete in the current UI owner through session state.

Canonical save compares the original note hash inside the same Room transaction that writes its new definition, learning schedule and bounded operation receipt. The operation binds journal identity, revision, digest and optional copy destination. A replay returns its committed receipt without applying the old form again. Receipt acknowledgement can supersede an older private revision when quota/disk failure prevented its latest write; this permits saving accepted work canonically despite private storage limits. Cleanup happens afterward and can be retried on reopen. A conflict leaves both canonical content and private work intact; explicit Save a copy uses a fresh identity and fresh learning progress.

Image pins conservatively union current/undo/redo and in-flight imported assets under the journal owner. Acquire these before a draft is published and retain them until actual save/discard cleanup. Async attachment completion reads the latest live form. Private records remain outside full library and selected-content exports. Saving definition/receipt does not depend on another successful private-file write. Schema-neutral workspace receipts require a higher development versionCode because older strict serializers must not be presented as a safe downgrade.

Unchanged note-to-sheet conversion updates the learning kind while preserving its schedule; title/chapter changes also preserve progress. Body changes intentionally refresh the current review schedule and retain historical evidence. Questions, cards and Q&A still require their own raw-field codecs and transactional save integration; note implementation is not a claim of general editor completion.

ADR 045 acceptance: notes/sheets pass 320 JVM tests, 20 selected native/UI checks per API26/API37 and four separately verified force-stops on the final debug APK. Raw tag text carries an explicit edited marker so untouched imported comma-containing tag identities survive unrelated edits; older private Note-only forms remain readable. The next general editor rollout must retain raw incomplete fields and these same transaction/media/current-owner contracts.


### ADR 046 — Explicit user-key AI and local learning preferences (2026-11-29)

Groq Free is the initial optional provider: fixed platform-TLS endpoint, GPT-OSS structured outputs, user-owned key and provider account, eligibility/processing confirmations, no shared key/backend/retry/model fallback. Ordinary study remains offline. INTERNET is a normal permission for the optional request path; rich-content WebViews explicitly block network loads. Provider browser links have a selectable-address fallback.

Pure AiAuthoring owns bounded typed request/output validation, frozen selected context, local stable identities, advanced quiz/native-card materialisation and source-version checks. AiRepository owns an explicit draft/review/send/result/save state machine, cancellation and a single Room transaction for content plus a bounded request receipt. A late cancelled result cannot become saved content. Advisory feedback never rewrites scores, finished attempts or append-only assessments. Editing an existing note requires its frozen version or explicit save-as-new rescue.

Android Keystore AES-GCM protects key/settings in noBackup storage. Raw credentials are absent from saved-state registries and library backups; key entry uses a non-saveable TextFieldState with OutlinedSecureTextField. Private unfinished request/result storage is separate from canonical study content, retained on corruption, and excluded from backups. Android8 AtomicFile does not remove .new files, so explicit discard/forget also removes only that owned pending file.

The optional study profile is ordinary local DataStore preferences and full-backup data. It is excluded by default from requests; an explicit include switch freezes its exact text into the send preview. Provider keys do not import ChatGPT memories or chat history. No inferred preferences, automatic history sharing, file upload, OCR or transcription is added. See BYOK_INTEGRATION.md and PRIVACY.md for provider/data boundaries and verification status. Synthetic live NOTE generation on the host and QUIZ generation/save/grading on API26/API37 were accepted on 2026-11-30; see VERIFICATION.md for the exact checkpoint and evidence limits. Simulated transports must never be reported as live success.


### ADR 047 — Optional reading controls, local goals and private launcher summaries (2026-11-30)

Additive defaulted Preferences fields carry note/sheet typography, AMOLED dark surfaces, a custom RGB accent, study goals, optional achievement visibility and welcome dismissal. Existing palette and system/light/dark choices remain independent. Accent values are parsed before styling and adjusted against the actual surface; button foregrounds retain AA text contrast. Rich/plain readers share bounded text/line settings, while code/mathematics retain their own fonts. Focus reading is an explicit dismissible dialog with Android back support and a visible exit.

Goals and calendar are pure engine projections using the existing analytics evidence and current local dates. Weeks start on Monday. Goals do not modify schedules or gate study; achievements are opt-in descriptive local thresholds, not claims of retention or mastery. Calendar separates recorded activity from future plans/exam milestones and links to the saved day plan. Sample content is added only after an explicit confirmation, uses fresh identities and never fabricates completed history. The welcome banner can be dismissed without importing it.

Storage measurement reads file sizes on IO, limits traversal, rejects aliases/escaped paths, discloses partial results and excludes APK/external-backup sizes. Reclamation remains a distinct existing maintenance operation; original audio/PDF files are not automatically deleted.

A native RemoteViews widget uses the existing WorkManager stack rather than a new UI library. Launcher labels and shortcuts never contain study titles/answers. Counts default off in device-only DataStore; an explicit opt-out immediately withholds details and is rechecked after long Room work. Serialized preference writes and a generation token prevent an older enable operation from superseding a later opt-out. Updates use one complete small view, approximate 30-minute background work and explicit refresh/open/study hooks; no network or notification permission is needed for ordinary launcher actions. Pinning is a user-confirmed launcher request, not a claim that placement succeeded.

Wide root screens use a navigation rail, while high font scales use the compact menu. Guarded Activity key dispatch implements Ctrl+Alt+1–5 only on root screens, leaving editors and ordinary text-editing keys alone. Android's keyboard-shortcut helper exposes those combinations. Native acceptance must bind a real widget, test privacy/cancellation/error paths and actions, and inspect actual changed-window/large-font layouts; isolated RemoteViews inflation alone is insufficient. Stage acceptance is recorded separately in VERIFICATION.md.


### ADR 048 — Coherent generated-work ownership and publication (2026-11-30)

Frozen AI source capture pins image references before releasing its Room snapshot. The private store unions text/request/result references under a stable owner derived from its private directory, pins before atomic publication and hydrates older files before maintenance deletes anything. Corruption blocks cleanup; explicit discard removes owned files before releasing pins. Source deletion, Trash purge or separate private contexts must not invalidate recoverable work. This is local image ownership, not image upload: outgoing Groq context remains reviewed text only.

AI readiness follows the private write attempt. Preview/result/save cannot report idle before that attempt completes; failures stay visible, and canonical saving remains possible when private storage is full. Cancellation applies to an active request, not an already completed response. Canonical save plus acknowledgement remains serialized under the existing IO mutex and Room receipt transaction.

Revision-sheet generation reuses the editor controller's mutex/Room/pin/publication order instead of reading an unprotected source snapshot then preparing a draft later. The private journal is the completion record. A small saved target identity and resumed-owner effect navigate the current activity; no completion callback retains a destroyed screen. A prepared sheet can be reviewed without canonical saving, reopened after parent deletion and explicitly copied to an available subject. Existing histories and source definitions remain unchanged.

The public Activity key-dispatch callback is retained with a method-scoped lint exception for AndroidX core's library-restricted inherited bridge class; normal unhandled events still forward to super. Shortcut registration runs on IO. See the platform Activity dispatchKeyEvent contract and AndroidX core ComponentActivity implementation, rather than bypassing compatibility dispatch.


### ADR 049 — Explicit removal outside retained Trash (2026-11-30)

A reviewed deletion preview separates the ability to retain a portable Trash snapshot from removing active definitions. Ordinary deletion remains recoverable and respects the 100-snapshot/portable-byte budgets. If that cannot fit, offer scoped ZIP export and a separately acknowledged Delete without Trash action; never silently substitute it or discard earlier snapshots. Individual question/card/prompt exports disclose the containing collection. A definition hash and atomic DELETE operation receipt protect against stale/replayed writes. All thirteen root kinds reuse the same removal rules and preserve historical snapshots; a large live library need not fit a second retained copy before it can be reduced. Room commits definitions, schedules and receipt together. No schema/destructive migration is needed.

### ADR 050 — Editable card tags outside immutable Anki provenance (2026-11-30)

Original Anki tags participate in the unified offline index. Explicit card-tag overlays live in existing versioned KnowledgeState metadata, including empty overlays that suppress originals. Tags from one original note are edited together across currently present variants; original archives and stable import identity bytes never change. Card metadata supports the existing Anki bounds (1,000 tags of 300 characters), while other native content keeps its smaller limits. Per-tag autosaved UI keeps large tag lists outside instance-state bundles. Native copies and selected exports materialize fallback original tags before dropping source provenance. Full backups/Trash preserve overlays, including explicit emptiness. Anki exports carry direct card tags and split divergent source-note variants into independent identities rather than silently unioning tags. Whitespace/control-containing native tags cannot be represented by Anki and produce an explicit JSON/ZIP alternative error.

The final toolchain uses Gradle9.9.3 with its official distribution SHA256 and AGP9.5.3 from Google's Maven metadata. Billing9.1.0 remains the latest stable listed in official metadata and stays excluded from the default APK. See https://docs.gradle.org/9.9.3/release-notes.html and https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml. Dependency patches require fresh final builds and artifact acceptance.


## ADR 051 — Theme-consistent system bars

Activity and image-inspection windows use `WindowCompat.enableEdgeToEdge`. Material content draws beneath transparent bars, while the active app theme controls icon appearance through the insets controller. This avoids preserving a light system-derived navigation scrim after selecting an explicit dark app theme. The compatibility helper also owns cutout setup; the dialog does not repeatedly override its attributes.

The regression measures the actual rendered navigation background across dark/light/dark transitions rather than checking only an internal flag. Image inspection retains safe-drawing insets and its separate window icon configuration.
