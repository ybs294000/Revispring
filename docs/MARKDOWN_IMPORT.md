# Markdown notes and image bundles

Development builds support subject → Notes → Import Markdown bundle. Choose a ZIP containing `.md`/`.markdown` files and their image attachments, such as a zipped Obsidian vault selection or a Notion Markdown export. Standalone Markdown file import remains available. These features are not present in the preserved public 1.2 APK.

Common supported patterns are tested with synthetic format-specific ZIPs and real Android ContentResolver I/O. No live Notion account export or complete Obsidian plugin compatibility is claimed.

## Import behaviour

- Standard inline/reference Markdown images resolve relative paths, `..` within the archive, percent-encoded filenames, literal plus signs, Unicode normalization and case differences. Resolution uses validated archive keys only, never arbitrary filesystem paths.
- Obsidian `![[image.png]]` embeds become canonical local image references. Width hints use responsive sizing. `[[Note|alias]]` and Markdown `.md` links become native local-note links. Wiki basename fallback requires an unambiguous match.
- Referenced notes must be included in the archive. Missing/ambiguous targets remain visible and appear in preview warnings. Embedded notes become links; heading/block links open the destination at its start and warn. These are not full transclusion/anchor implementations.
- A shared enclosing folder is treated as the export wrapper. Remaining folder paths become unit labels within the selected subject. Nested paths use labels such as `Week/Topic`; the application currently has one unit level. Selecting an existing unit before importing assigns all imported notes there instead. Preview lists the resulting mapping.
- Existing units with matching names are reused when unambiguous. Note and generated-unit IDs are deterministic for subject/source path, allowing identical reimports to merge. Renaming/moving a source file changes its path identity. This is import, not synchronized editing: differing existing data causes the entire data import to reject rather than overwrite local work.
- Notion's trailing page-ID filename suffix is removed from displayed note titles while full filenames remain available for link resolution and preview.
- PNG/JPEG/WebP/GIF bytes are decoded and checked before preview. Only referenced accepted images are published on confirmation. Code examples, escaped embeds and mathematical source are protected from link rewriting. Original Markdown remains editable; imported references become `media:<sha256>` and `note:<id>`.

## Preview and limits

No library records or images are published during preview. Review image counts, folder mapping and warnings. A dedicated virtualized details view exposes every warning/mapping; the summary does not silently cap the underlying results. Cancel retains existing data. Confirmation repeats conflict checks, publishes immutable media and commits content through the same repository transaction as native bundles. Full native backups subsequently include these images and historical references.

ZIP limits follow MEDIA_AND_ARCHIVES.md. At most 5000 notes and 20 MiB of input Markdown text are accepted; notes remain bounded to 80000 characters and the resulting existing portable JSON format to 20 MiB. Oversized material fails explicitly without truncation. Larger bundles must be split into supported bounded imports. Invalid UTF-8 fails. Application metadata folders `.obsidian`, `.trash` and `__MACOSX` are ignored with notices; their scripts/plugins are never executed.

Notion database CSV properties, Obsidian plugins/front-matter semantics, arbitrary HTML resource embeds, PDFs, audio/video, SVG and remotely hosted images are not imported as readable attachments in this iteration. Unsupported files and missing Markdown image references are listed before confirmation; remote resources never download automatically. Safe Markdown/math reading remains offline. Standalone Markdown exports contain textual references; use a native ZIP bundle to retain image bytes.

Local note URLs accept only the app's bounded identifier syntax. The renderer removes all other anchors and still blocks remote/file/content navigation. Android handles validated `note:` targets through native navigation and checks that the note exists; imported HTML cannot execute scripts or navigate the WebView away from its pinned document.
