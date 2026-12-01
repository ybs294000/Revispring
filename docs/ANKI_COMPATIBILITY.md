# Anki interoperability

Revispring imports and exports common legacy/current `.apkg` packages. Import opens from Flashcards and provides a staged preview, subject/chapter mapping, warnings and conflict confirmation. Fresh native scheduling is the default; importing supported scheduling is explicit. Compatibility covers common declarative templates, not arbitrary add-ons, scripts, custom styling or Anki scheduler/FSRS parity.

## Package and database adapters

Legacy packages use SQLite `collection.anki21` with a JSON media index. Current packages use Zstandard-compressed `collection.anki21b` and protobuf media metadata; `collection.anki2` can be a compatibility placeholder. The reader supports bounded schema 11 and normalized schema 18 databases, preserves field/template order and converts nested deck separators to display paths.

ZIP paths, sizes, CRCs and required members are validated before persistence. Streaming decompression is bounded even when a frame omits its output size. Protobuf validation checks lengths, wire types, UTF-8, required-value duplication and filenames; unknown ordinary fields remain skippable. SQLite tables, row types, references, model blobs and text budgets are checked. Views, embedded NUL, disconnected cards and unsupported schema versions fail explicitly. Large text reads use Unicode-safe chunks rather than overflowing CursorWindow.

Android8 reads avoid Anki's unsupported custom `unicase` indexes through binary projections and explicit primary-index selection where required. Compression uses the Android zstd-jni AAR; native libraries and final packages are checked for 16 KiB alignment. JNI/R8 boundary rules must remain intact.

## Rendering and media

Templates support fields, FrontSide, common metadata, conditional/inverted sections, bounded nested cloze and explicit text/type/hint behavior. Expansion is bounded and non-recursive. Every result passes the shared offline sanitizer. Original HTML, literal Markdown punctuation, maths/chemistry, code/pre blocks and field whitespace retain defined behavior; unsafe markup and remote resources cannot execute or load.

Supported PNG/JPEG/WebP/GIF/plain SVG images retain exact bytes. Unsupported audio/video, active HTML, custom styles and missing media produce notices. This does not add arbitrary Anki audio support. Preview does not publish content or images.

## Identity, progress and tags

Native identities derive from subject, original GUID, model and template/cloze ordinal. Unchanged-source reimport preserves native progress. Original models/notes/deck paths/scheduling/media identities are stored once per source archive, independently of immutable native review snapshots. Imported buried/suspended cards do not silently enter the normal due queue.

Original tags are searchable. Editing a card's direct tags updates present variants of the same original note without changing the immutable archive/import identity. Empty overlays suppress originals. Card tags allow up to 1,000 entries of 300 characters; other native content retains 30 tags of 50 characters.

Full backups and Trash preserve original source and explicit overlays. Selected native sharing retains effective tags/current content while omitting hidden original fields. Anki export includes direct tags; inherited subject/chapter/deck tags and native relationships require JSON/ZIP. Whitespace/control-containing native tags produce an explicit export error instead of silently losing metadata. Divergent restored overlays separate exported note identities.

## Export

Collection Manage > Export Anki package offers current compressed or legacy transport and opt-in native progress. A private staged writer creates bound-value SQLite tables, closes and integrity-checks the collection, then writes the completed archive to the chosen destination. Unchanged notes retain original GUIDs/common types/cloze ordinals; changed or native advanced cards become independent rendered Basic notes. Template HTML/CSS are sanitized for offline use.

**Unchanged original notes include all original fields, including hidden fields.** The export dialog explains this. Use selected native content bundles to share current visible definitions without hidden source fields. Native template/typed/occlusion authoring policies and audio cues are not losslessly represented by Anki export; warnings identify these boundaries.

## Independent verification

Official Anki is development tooling only; its application code is not bundled. Generated synthetic fixtures cover Basic/reversed/optional-reversed/cloze, nested decks, Unicode, maths, exact images and unsafe markup. Tooling opens fresh disposable collections, never a user's Anki profile.

```powershell
python -m venv artifacts/compat-tools
artifacts/compat-tools/Scripts/python.exe -m pip install anki==26.9.4 zstandard==0.25.0
artifacts/compat-tools/Scripts/python.exe -X utf8 scripts/generate_anki_fixtures.py --write-test-resources
```

Independent checks reimport actual Android-written legacy/current/progress packages and compare original GUIDs, rendered card counts, exact fields/maths, image checksums and explicit progress behavior. Use `scripts/verify_android_anki_exports.py` only after the native writer has completed. Final minified compressed-import/export acceptance is required separately on the exact signed APK. Actual evidence is recorded in [verification](VERIFICATION.md) and [release identity](RELEASE_1_4.md).

References: [package protocols](https://github.com/ankitects/anki/blob/main/proto/anki/import_export.proto), [templates](https://docs.ankiweb.net/templates/intro.html), [cloze](https://docs.ankiweb.net/editing.html#cloze-deletion), [zstd-jni](https://github.com/luben/zstd-jni).
