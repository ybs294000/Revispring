# Rich-content completion phase — 2026-11-24

The user authorized a comprehensive expansion and further testing, with a checkpoint first. Baseline is commit 75b71e2; annotated tag checkpoint-before-rich-content-2026-11-24 preserves it. The public 1.2 beta and files must remain available until a new verified build exists. All items below are required work, not statements of implementation.

## Acceptance requirements

- Finish phase-four beta/Pro conveniences and the tested public-purchase preparation. Private beta remains fully unlocked; no live sale is claimed without Play configuration/license tests. Core authoring, grading, accessibility and manual data recovery remain free.
- Author, import, display, preview and export complex mathematical expressions in question prompts/options/hints/explanations and flashcard fronts/backs, plus notes/Q&A/review snapshots. Bundle renderer assets locally, support inline/display delimiters and common AMS structures, chemistry where supported, graceful syntax-error/source fallback and accessible reading. Never fetch renderer code/fonts from the Internet or enable executable user HTML.
- Import, attach, display, inspect/zoom, back up and restore images in study content. Use stable content-addressed media identifiers, validate types/dimensions/bytes and preserve media needed by historical attempts/reviews after source edits/deletion. Missing/unsupported images must be surfaced. Prevent arbitrary file or remote-resource access.
- Native portable bundles carry content, presets/settings/history and media, with a versioned manifest. Include full-library and selected-collection exports, preview, conflict handling and atomic imports; preserve existing JSON/CSV/Markdown compatibility. Reject unsafe paths, duplicates, corrupt/truncated media and oversized or bomb archives before persistence. Do not export device grants, credentials or purchase receipts.
- Anki deck-package import/export supports legacy and current compressed formats, nested decks, Basic and reversed cards, cloze notes, commonly used safe template fields/conditionals, local media and mathematical markup. Preserve stable identifiers and provenance; make scheduling import explicit and distinguish Anki scheduler metadata from native scheduling. Surface unsupported audio/video/add-on/script/template constructs in the preview rather than silently claiming parity. Validate real round trips with independent Anki tooling and fixtures, not just self-generated data.
- Support larger realistic collections safely: avoid Android CursorWindow failures from large serialized rows, preserve existing Room data through migrations, bound archive/image parsing and measure representative larger imports. No destructive migration or silent truncation.
- Tighten editing, import progress/cancellation, large-text/landscape and navigation behaviour. Test algorithms independently, then storage/media/provider/rendering boundaries, real release input and targeted visual cases. Cover process interruption, invalid imports and historical data retention.
- Keep an installable checkpoint APK throughout. Final debug/minified release/bundle, relevant test suites, independent test counts, signature/checksum and exact-artifact smoke checks must pass. Record files, decisions, commands, actual evidence and unresolved external gates. No declaration of completion based only on a narrow test or absent failures.

## Working design

Use the pure JVM engine for format validation, math/media tokens, template/cloze transformation and scheduling/Pro policies. Android adapters own SQLite/APKG I/O, private media files, local WebView/bitmap rendering, SAF and background work. Avoid a full Anki runtime in the Android application; independent Anki tooling is for compatibility tests only. Vendor a maintained offline maths renderer with licence notices and restricted trust/expansion settings.

Newer APKG formats use Zstandard-compressed database/media plus a protobuf media index. Legacy-only parsing would be incomplete. Generic chunked payload storage will protect larger snapshots and collections from CursorWindow row limits before size limits are raised. New media/provenance records and migration paths must be schema-exported and tested.

## Evidence checklist

Implementation, adapters, renderer, migrations, real-format fixtures, round-trip proofs, regression suites, visual cases and final APK delivery are currently pending. Accepted scope is not reduced by this status. Public Play/account verification remains an external owner-controlled release gate.
