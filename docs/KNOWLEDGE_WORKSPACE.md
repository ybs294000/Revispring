# Search and connected content

The library provides offline full-text search, unified tags, favourites, ordered pins, recently opened content, backlinks, explicit relationships and an optional concept map. Typed kind/ID pairs prevent different content kinds from aliasing when raw identifiers match.

Tags inherit through subject/chapter/collection membership. Direct and inherited tags are displayed separately. Saves compare expected values so unrelated edits survive. Original Anki tags are searchable; editable per-note variant overlays preserve the immutable source archive. Empty overlays suppress original tags without rewriting provenance.

## Search boundaries

The ephemeral index builds off the UI thread, supports AND terms and quoted phrases, paginates results, hides archived content by default and honours cancellation. All-library indexing rejects more than 50,000 items,20 million characters or100,000 edges rather than silently truncating. Narrow the scope to a subject/chapter when necessary.

Search covers question/card answers and hints, notes/sheets, Q&A, PDF sidecar annotations/bookmarks, audio listening notes/bookmark labels and syllabus titles. It does not transcribe audio, OCR images or index binary PDF page text.

## Links and relationships

Sanitized rendered anchors supply note/document links, excluding code examples and executable HTML. Stable source citations and playlist membership also form relationships. The bounded concept map has a labelled list alternative; large system text favours that list. Connections are navigational metadata, not grades or estimated knowledge probabilities.

Unavailable references remain portable while live search hides them. Shortcut views offer explicit missing-pointer cleanup; a transaction rechecks availability so restored content keeps its pointers. Authored tags and relationships are retained.

## Portability

Full backups retain metadata. Selected bundles carry authored tags and relationships with included endpoints, excluding personal favourites/pins/recent history. Conflicting authored metadata rejects atomically. Recency survives empty-target restore after device-clock rollback. CSV/Anki cannot preserve the entire workspace graph; native JSON/ZIP is required. See [Anki tag rules](ANKI_COMPATIBILITY.md), [independent copies](CONTENT_DUPLICATION.md) and [verification](VERIFICATION.md).
