# Phase Six — authorized 2026-11-26

Baseline: verified Revispring 1.3 beta, commit cd74b0a, tag checkpoint-before-phase-six-2026-11-26. Preserve its APK, checksum, download and source history. New development is on phase-six. No new feature is called complete until its algorithm/storage/UI/portability boundaries and appropriate final minified artifact are verified.

## Inventory and delivery order

Existing: subject/unit organization, search/category filters, note tags/internal links, bulk collections, verified backups, exam configuration presets, durable quiz/focus recovery, scoped recall/reminders/daily limits, plan suggestions, themes, common Anki interoperability, large-library checks and separate purchase preparation. An optional sample quiz and daily focus goal already exist; expand them instead of duplicating them.

Required missing work, grouped into testable stages:

1. Pure learning analytics and honest metric definitions; exam/syllabus/priorities/milestones and bounded automatic planning; versioned workspace state and backward-compatible persistence/backup.
2. Audio notes: import/recording with explicit microphone action, subject/unit playlists, ordering/bookmarks/speed/seek/resume, background media-session playback and audio cards. Original audio must be portable; playback/timer notifications stay distinct.
3. New objective/typed/self-assessed question types, passages/cases and native flashcard authoring for cloze/reverse/templates/image masks. Preserve old grading versions and attempt snapshots. Descriptive/AI suggestions must not masquerade as objective correctness.
4. PDF workspace: private document attachment, page navigation/bookmarks/highlights/annotations/selected-passage content creation and printable content export, with supported API26 fallbacks and bounded rendering.
5. Unified content index, backlinks/relationships/tags/full-text search, favorites/pins/recent items/duplication, safe trash/recovery and authoring undo. History and attachment reachability must survive delete/restore.
6. Optional BYOK provider integration, off by default, explicit consent/request/selected-context preview, secure local keys, bounded calls/cancellation/errors and testable transport. No hosted backend or developer-funded tokens. Core offline use must not depend on network/key access.
7. Reading typography/focus mode/accent/AMOLED, calendar/optional achievements/custom goals, onboarding and explicit sample library, storage dashboard, widgets/shortcuts/keyboard/tablet/accessibility adjustments.
8. Full regression/migration/backup/import tests, actual final APK audio/media/PDF/Anki/interruptions/permission smoke and focused visual review; publish only verified artifacts and record practical limits.

All items above remain required; the order does not defer the latter items out of scope. New capabilities must be discoverable without overwhelming reading/study screens. No paid service purchase or account setup is authorized. Real Play billing and owner console/physical-phone gates remain external.

## Verification record

Implementation started. Baseline evidence is in RELEASE_1_3.md. New-stage results are appended here and in VERIFICATION.md; old test counts do not validate unbuilt new features.

### Core foundation

193 JVM tests pass (13 new), zero failures/errors/skips: analytics separates objective quiz accuracy from self-rated recall, avoids duplicate quiz logs, retains deleted-source evidence, excludes future events and respects scoped pauses; focus duration merges overlaps and splits DST/local days. Exam planning preserves existing tasks/budgets, prioritizes topics, exposes unscheduled work and rejects stale/repeated applications. Audio queue validation covers identity-preserving resume, deletion, seek bounds, repeat modes, playlists, bookmarks and metadata. These are engine results, not a claim that the new screens/playback/recording are implemented yet. Evidence: artifacts/verification/phase6-core; build logs: logs/phase-six.

### Phase Six workspace checkpoint — 2026-11-26

201 JVM tests and 10 focused Android tests per API26/API37 emulator passed, zero failures/errors/skips. Debug APK/test APK assembly and lint passed (0 errors; existing warnings retained). Room 5→6 is additive; v6 JSON/workspace and v2 binary bundles preserve exams, audio playlists and verified attachment descriptors. WAV/PDF native inspection, hash tamper/repair, cancellation, stale plans and analytics recreation were exercised. Audio playback/recording and later Phase Six features are not covered by these results. Evidence: artifacts/verification/phase6-workspace; logs/phase-six.

### Phase Six audio/exam integration checkpoint — 2026-11-26

201 JVM tests and 21 Android tests per API26/API37 emulator pass, zero failures/errors/skips. Debug/test APKs build; lint passes with 0 errors and 10 warnings. Actual ExoPlayer playback advances with the activity stopped, seeks, changes speed/repeat/track, preserves explicit reconnect/resume and resets a completed track. Controller-supplied URIs cannot override verified private paths. Native WAV/PDF inspection includes tamper/repair metadata preservation and cancellation. A binary audio bundle round-trips original bytes, listening notes, bookmarks, subject/unit and playlist order into a playable restored private path. Tests cover denied Android microphone permission, independently tested permission guards, finalized/idempotent recovery, invalid drafts and destination failure. Recovery fixtures contain synthetic WAV bytes, not a real recorded microphone sample.

Playlist ordering/text/bookmark edits and exam syllabus edits survive recreation. Exam proposals are reviewed/applied and cannot duplicate existing tasks; transport and authoring updates preserve each other. Two explicit API37 screenshots were visually inspected: audio library and an authored exam, Sky palette in dark mode; visible text/control spacing and contrast look sound with no obvious clipping. This is a focused phone-size check, not complete accessibility/tablet/physical-device acceptance. Evidence: artifacts/verification/phase6-audio, including native XML and visuals; logs/phase-six/20261126-191258-929-phase6-media-restoration-verified.log.

This is an intermediate 1.4 development checkpoint. Advanced assessment/cards, audio cards, PDFs beyond attachment inspection, shared recovery/indexing, BYOK, remaining appearance/navigation/workspace improvements and final minified artifact regression remain required. No 1.4 APK has been publicly released. The verified 1.3 release remains unchanged.

### Audio backup boundaries — 2026-11-27

202 JVM tests and 16 focused Android tests on each emulator (API26/API37) pass with no failures/errors/skips; debug/test assembly and lint pass. The current transport position is flushed before manual/automatic backup. Regular five-second transport checkpoints no longer create new whole-workspace payload versions. Native read-back includes the original audio and checkpoint position, plus images; previous verified backups remain protected on failed write/read-back/retention. JSON preview warns about absent binary references and distinguishes included audio/PDF files. Equal content-addressed audio with another display name remains compatible; incompatible descriptors reject. Evidence: artifacts/verification/phase6-backup-boundaries. A private debug checkpoint is retained at artifacts/checkpoints/phase6-audio, clearly marked incomplete; it is not a public 1.4 release.

### Advanced assessments checkpoint — 2026-11-27

220 JVM tests and 27 focused Android tests on each API26/API37 emulator pass, with zero failures/errors/skips. Debug/test APK assembly passes; lint reports 0 errors and 9 warnings. Numerical tolerances, normalized text blanks, stable matching, ordered responses, pending descriptive grading, append-only self-assessment history, passages/cases and CSV v2 are covered. Native checks exercise all five response controls, authoring/recreation, immediate typed-response navigation, original completion snapshots, legacy quiz flows, large payloads and offline rich maths. A single API37 Sky/dark completion screenshot was inspected: pending status, original-snapshot toggle, answer review and wrapping are legible without visible clipping. This is limited visual evidence, not complete device/accessibility acceptance.

Evidence: artifacts/verification/phase6-assessment; successful log logs/phase-six/20261127-104050-850-advanced-assessment-controls-native.log. Written scores remain explicitly self-assessed and excluded from objective accuracy; unassessed written answers cannot pass an exam or become automatic wrong-answer reviews. Original attempts stay immutable. Earlier test-helper/control failures were corrected before this passing run. This private checkpoint does not establish the later flashcard/PDF/BYOK stages or a final minified 1.4 release.

### Native cloze/reverse/template/typed cards checkpoint — 2026-11-27

228 JVM tests and 12 focused Android tests per API26/API37 pass, zero failures/errors/skips; debug/test APK assembly and lint pass. Native coverage includes grouped stale-safe writes, unrelated-edit preservation, removed cloze schedules with retained history, typed-policy schedule reset and historical comparison, authoring/recreation and the existing note/Q&A/focus/reflection/study flows. Source/rendered consistency, stable variants, bounded templates, Unicode comparison, CSV v1/v2 and JSON history are covered by engine tests. The preceding broader run also exercised content repository/portability, but was not accepted because its typed-switch test helper failed. The corrected focused run above is the accepted checkpoint.

Android instrumentation first caught an ICU regex initialization error that the JVM accepted; closing-brace escapes fixed it before acceptance. Then the typed-switch helper was corrected to use its accessibility label. Evidence: artifacts/verification/phase6-native-cards; logs/phase-six/20261127-111132-718-native-cards-controls-verified.log. One API37 Sky/dark typed-entry screenshot was inspected: prompt, retained answer and reveal action are readable and unclipped. Its captured painted frame is before reveal, so it is not visual proof of the revealed guidance (the guidance is asserted by native semantics tests). Image occlusion, audio cards, PDF/BYOK/other remaining Phase Six scope and exact final minified verification remain required. No public 1.4 release is implied.

### Audio flashcards checkpoint — 2026-11-27

232 JVM tests and 16 Android tests per API26/API37 pass, zero failures/errors/skips. Debug/test APK build and lint pass (0 errors, 9 warnings). Actual Media3 playback applies a stored 2–4 second excerpt, ends at its clip boundary and explicitly resumes a separately saved six-second library position. Late transport writes cannot overwrite that held queue. Controller URI/clip substitutions are ignored; historical clips still resolve after source edits. Selected deck/history ZIP restore verifies original WAV bytes and cue definitions without needing a surviving audio note. Original background playback/seek/speed/repeat/reconnect/completion, playlist/bookmark/microphone-denial UI and native cloze/template/typed storage/UI checks also pass.

Authoring tests reject out-of-duration bounds, retain edits through recreation, never autoplay a newly opened card and pause its excerpt after rating. One API37 Sky/dark audio-card screenshot was visually inspected: prompt, labelled replay/pause and duration fit without visible clipping. The painted frame is before reveal; the revealed answer and saved review are asserted separately by native tests. Evidence: artifacts/verification/phase6-audio-cards; logs/phase-six/20261127-112245-546-audio-cards-native.log. Synthetic WAV playback is not a physical microphone/audibility/OEM check. Native audio exports explicitly disclose that ZIP includes the entire source recording and Anki omits audio cues. The preserved 1.3 APK SHA remains 7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9. Image occlusion and other remaining Phase Six acceptance are still required; no final/public 1.4 artifact is claimed.
