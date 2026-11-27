# Native advanced flashcards — development

The private Phase Six branch adds deterministic groups of rendered flashcards. Basic, reverse-pair, native cloze and constrained Markdown-template authoring share the existing offline rich reader. Each variant stores its authoring source and its current rendered faces; review events store independent faces and the typed-answer policy used at review time.

Cloze uses the existing bounded Anki parser, including repeated ordinals and balanced nested/math braces. Editing a group preserves the IDs of surviving ordinals; removed variants lose their current schedules while completed events remain. A reverse pair has two independent schedules. Templates support only {{front}}, {{back}} and {{hint}}, expanded once; there is no script execution or recursive field expansion.

Typed recall compares Unicode-normalized text with explicitly authored alternatives, with optional case sensitivity. The comparison is guidance; users still choose Again/Hard/Good/Easy themselves. Typed policies are included in immutable learning snapshots and content-change checks.

JSON format 6 and flashcard CSV v2 preserve native authoring metadata. Original CSV v1 remains supported and is still emitted for ordinary cards. Anki export produces rendered Basic notes for native variants and warns that authoring/typed policies are not preserved in Anki; use JSON/ZIP for native backups. This is not a claim of lossless native-to-Anki template conversion.

Implementation and verification are in progress. Image occlusion, audio cards, interruption/recovery tests and final minified APK acceptance remain required. No public release is implied by this document.

## Platform references for the next media stage

Audio-card excerpts will use Media3 ClippingConfiguration start/end bounds rather than modifying or transcoding the original file. Resolve cue identity and private URI from stored content; controller-supplied URIs and clipping metadata must never override stored definitions. References: https://developer.android.com/reference/androidx/media3/common/MediaItem.ClippingConfiguration and https://developer.android.com/reference/androidx/media3/common/MediaItem.ClippingConfiguration.Builder .

PDF selection needs an honest compatibility boundary: PdfRenderer.Page.getTextContents is available from API35 and runs on a worker thread. API26 reading still works through bounded page rendering; scanned/image-only pages may contain no extracted text. A region-to-image or manually entered excerpt fallback is required. Reference: https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page . This is design research, not an implementation or verification claim.

## Android compatibility finding — 2026-11-27

The initial eight JVM native-card tests passed, but Android instrumentation caught a template-class initialization error on both API26 and API37. The slot regex escaped opening braces but treated closing braces as literals, which the desktop regex implementation accepted and Android ICU rejected. No release is accepted from that run. Escape both closing braces and repeat native authoring/storage/legacy-study checks before accepting this checkpoint. This finding demonstrates why JVM coverage is supplemented by device tests.

Accepted current checkpoint: 228 JVM and 12 Android tests per emulator, lint passing; see VERIFICATION.md. The compatibility finding above is fixed. Later card/media capabilities remain in progress.

## Image occlusion — implementation under verification

Choose a raster diagram in the card editor, add up to twenty stable covered regions, set their bounds by long-press/drag or exact percentages, and provide an answer description per region. Saving generates one static masked PNG per region and retains the original. Ordinary rich-image/SVG cards remain available; SVG is not a native occlusion input and animations use the first frame for covered faces. Replacing a diagram preserves normalized regions for adjustment.

The current branch uses a small group-version hash for stale edits and recreation instead of copying whole generated collections into Android saved-state. Optional audio authoring is collapsed until requested; existing excerpts remain attached when hidden. Native ZIP is required to carry image bytes; JSON/CSV v2 preserve authoring/reference metadata only. Anki exports are rendered Basic faces with a warning about native template/occlusion authoring metadata.

Engine/build preflight passes; platform pixel, cleanup/restore, authoring and 100-variant recreation checks are running. This paragraph is not final acceptance. Shared recovery/undo, PDFs, BYOK, remaining product features and final minified artifact verification remain required.

### Native image occlusion and large-group editing checkpoint — 2026-11-27

240 JVM tests and 20 Android tests per API26/API37 pass with zero failures/errors/skips. Debug/test APKs build; lint passes with 0 errors and 9 warnings. Native pixel checks verify opaque region bounds, unchanged outside pixels and unchanged original bytes; answer-only edits reuse masks, geometry changes regenerate them, cancellation and unsupported SVG leave the original intact. Cleanup and a fresh private-storage ZIP restore preserve original/masked images, including absent variants and historical faces. Actual image-result-contract import, accessible numeric bounds, image description and draft recreation save two native cards. Anki engine export includes both rendered image faces and warns about flattened authoring metadata.

The 100-variant editor asserts its actual saved-state bundle stays below 400 KB, recreates the activity and saves all variants. Its first run exceeded the 30-second save wait: repeated cloze parsing compiled regexes even for plain child text. A shared regex, plain-text fast path and bounded/thread-safe 16-source parse cache fixed the same native case without increasing the timeout; concurrent alternating-source tests protect isolation. Existing flashcard/audio-card, note/Q&A/focus/reflection, image attachment and large-font/landscape/zoom reader regressions also pass.

One API37 Sky/dark authoring screenshot was inspected with a synthetic green diagram: selected mask, region chips, bounds, answer and adjustment controls are visible and legible. This is an instrumented editor harness using the real theme, not full physical-device/tablet acceptance. Evidence: artifacts/verification/phase6-occlusion; successful log logs/phase-six/20261127-115039-023-image-occlusion-cloze-performance.log. Shared trash/undo/draft recovery, PDF workspace/print, BYOK, remaining product work and final minified acceptance remain required. No public 1.4 release is claimed.
