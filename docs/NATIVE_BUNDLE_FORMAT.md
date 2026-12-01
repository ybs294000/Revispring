# Native portable media bundles

Settings provides full-library bundle export/import. Selected exports are available from subject/chapter, quiz, flashcard/Q&A collection and note/sheet screens. Anki and common external Markdown/image ZIPs use separate adapters; see ANKI_COMPATIBILITY.md and MARKDOWN_IMPORT.md.

A UTF-8 ZIP contains exactly these regular files:

- `manifest.json`: strict JSON with `format: "studyapp-bundle"`, `version` 1 or 2, `librarySha256`, `media` (image records) and `attachments` (audio/PDF records). Version 2 is emitted when binary attachments are present; image-only bundles use version 1.
- `library.json`: versioned StudyApp JSON, currently format 6. Retains subjects, units/chapters, quizzes, attempts, schedules, decks, notes/sheets, Q&A, review snapshots, sessions, reflections, plans and optional preferences.
- `media/<id>` for each declared asset, where `id` is the lowercase SHA-256 of its exact bytes. Filenames and MIME/dimensions are metadata, never imported filesystem paths.

`attachments/<id>` contains each declared immutable audio/PDF original in version 2. Descriptors match the library attachment list exactly.

The manifest lists exactly the embedded media referenced by serialized content, including historical snapshots and Trash. Code examples do not create image references. Missing/unreferenced/duplicate entries, unsupported versions, invalid UTF-8, size/CRC/hash failures and unsafe or ambiguous paths reject the candidate. Limits match MEDIA_AND_ARCHIVES.md; manifest is at most 4 MiB, library JSON at most 20 MiB and images and binary attachments together at most 19,998 objects. Oversized libraries need smaller supported exports rather than silent truncation.

Android preview independently decodes supported raster images and verifies declared metadata against actual bytes, then checks the complete candidate against current database records. Preview does not publish images or write library records. Cancelling/superseding discards staging; progress is shown with a cancellation action. Preview survives activity recreation through its ViewModel. Process death loses the transient preview; choose the archive again. App-private cache staging is not a saved backup.

Confirmation rechecks conflicts, publishes immutable verified media and imports records in a Room transaction that repeats conflict checks. Identical identifiers/data merge idempotently; differing data rejects without overwriting existing records. A failed/cancelled commit may leave unreferenced private objects; coherent storage maintenance reclaims only unreferenced eligible objects. It cannot create committed records pointing to not-yet-published images. Historical snapshots keep independent references.

Preferences restore is optional and follows the data transaction through DataStore, as with existing JSON imports; the two stores do not share a transaction. A preferences-write failure is reported and does not roll back the already committed content. Retrying the unchanged data is idempotent. Device permissions, alarm access, URI grants and credentials are not granted/restored from an archive. Timer delivery state follows existing historical-alert suppression.

Export constructs the complete ZIP in private cache before opening the selected destination for writing. Android document providers can still fail during the final copy; incomplete output must not be treated as a successful backup. JSON and standalone Markdown preserve textual image references only; use a bundle to carry image bytes. Plain JSON/CSV/Markdown compatibility remains available.


## Selected exports

The same versioned container carries a selected subject, chapter or individual collection. Required subject/chapter parents are retained with their stable IDs. Subject exports include all current content categories and empty chapters; chapter exports include all categories inside that chapter, independent of the visible search/category tab. Overlapping explicit scopes form a union. Missing or empty selections fail instead of exporting the entire library. The snapshot is re-read and validated before the destination is opened for writing.

Sharing excludes progress by default. An explicit Include review history switch adds matching quiz attempts, review logs/schedules and learning snapshots/schedules, including snapshots for deleted items within the selected current collection. Media needed by those snapshots travels too. Deleted collections cannot be selected; quiz logs whose removed question has no surviving selected attempt cannot be attributed back to a collection. Use full-library backup for complete historical recovery. Personal preferences, daily plans, timers and focus-session reflections are always excluded from selected exports.

Links/source IDs pointing outside the selection remain textual references; other private notes are not automatically pulled into a shared file. The export dialog explains this and the history choice. Picker cancellation writes nothing. Scope/history are saved before opening the system picker so recreation or a later screen selection cannot silently widen the export. Existing import preview/conflict rules apply; a selected export does not enable overwriting changed records.

Full-library format 6 packs retain shared Anki provenance and source-media mappings. Selected sharing exports retain current card IDs/content and optional native review history, while omitting original hidden Anki fields/templates. Use full-library backup for complete original-source recovery.
