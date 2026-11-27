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
