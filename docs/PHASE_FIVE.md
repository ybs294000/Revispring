# Rich content and interoperability

Revispring supports offline Markdown, mathematics, chemistry and private images across study content and historical review. Version 1.3 introduced the rich-content baseline; version 1.4 retains those contracts alongside audio and documents. Protected release artifacts are listed in [release channels](GITHUB_BETA_RELEASE.md).

## Rendering and images

KaTeX/mhchem assets are bundled locally. Imported scripts, external resources and untrusted HTML capabilities are blocked. Raster images and bounded plain SVG are staged, checksum-verified and served from private storage. Editors provide attachment descriptions, preview and image inspection. Historical snapshots and unfinished drafts retain referenced media through cleanup and supported restore.

## Markdown notes

Standalone Markdown and ZIP bundles support common Obsidian vault selections and Notion Markdown exports, relative image assets, supported internal links and folder mapping into subjects/chapters. Preview reports missing assets, ambiguous titles and unsupported constructs before commit. A standalone file cannot provide absent sibling image bytes. Full Notion database or Obsidian-plugin compatibility is not implied.

## Native bundles

Full and selected exports preserve required parents, stable IDs and supported media. Sharing omits private preferences/plans and hidden source fields; matching history is explicit. Import validates archive paths, CRC, bounded expansion, references and conflicts before atomic publication. Cancellation and failure leave existing content intact.

## Anki

Common legacy and modern compressed APKG packages support original GUIDs, constrained templates/cloze, local media and explicit scheduling choices. Source archives remain immutable; native edits and overlays retain provenance. Unsupported scripts/add-ons and rendering differences produce warnings. Exact minified import/export is checked with independent official Anki.

## Recall and storage

Subjects and chapters retain stable IDs. Scoped recall includes inherited adaptive/fixed/weekday recurrence, pause, reminder slots, quiet hours, snooze and deduplicated digests. Large libraries use checksum-verified chunk storage and bounded imports. Cleanup follows coherent history/draft/media roots and never treats malformed private work as permission to delete its assets.

See [Markdown import](MARKDOWN_IMPORT.md), [Anki compatibility](ANKI_COMPATIBILITY.md), [bundle format](NATIVE_BUNDLE_FORMAT.md), [storage maintenance](STORAGE_MAINTENANCE.md) and [verification](VERIFICATION.md).
