# Import and export

Current full exports use JSON format6 and media ZIP version2. Advanced quiz/card CSV uses version2; older supported formats remain readable. JSON and CSV contain metadata and references, while portable ZIP includes supported binary media. See [the complete format specification](JSON_FORMAT_SPEC.md), [Markdown import](MARKDOWN_IMPORT.md) and [Anki compatibility](ANKI_COMPATIBILITY.md).

## Legacy JSON and choice CSV v1

The legacy JSON envelope uses `format: "studyapp"`, integer `version: 1`, arrays `subjects`, `chapters`, `quizzes`, `attempts`, `reviews`, `reviewLogs`, optional `preferences`. Export from Settings creates a complete backup; quiz export creates a content-only pack with its subject and optional chapter. No StudyDesk/Flutter schema compatibility is claimed.

IDs must match `[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}`. Generate UUIDs for new records. IDs are stable across exports. Question IDs must be globally unique within the library. Option IDs must be unique within a question. Historical attempt snapshots are independent from editable source questions.

Import merges identical records by ID, rejecting the whole database import if any ID refers to different content. It is intentionally not an overwrite/restore-current-version operation. Import into a clean installation to restore a backup that conflicts with modified local data. Back up current data first. Preferences are restored only when explicitly selected; DataStore preference restoration is separate from the Room data transaction.

Files are UTF-8 with a 20 MB limit. Unsupported versions, unknown JSON properties, malformed CSV, orphan references and invalid grading rules are rejected before persistence. Quiz CSV supports a maximum of 2000 questions. Empty quizzes can be authored but cannot be started.

CSV columns, in order:

```text
studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json
```

Version is `1`; type is `SINGLE`, `MULTIPLE` or `TRUE_FALSE`. Options JSON is an array of `{ "id": "...", "text": "..." }`. Correct IDs JSON is an array of option identifiers. Marking JSON is optional and contains integer milli-points: `{ "correct": 1000, "wrong": -250, "hintPenalty": 0 }`. Blank marking inherits quiz defaults. Export a quiz as CSV for a correctly quoted template. CSV carries question definitions; quiz configuration and history require JSON. Standard RFC4180 quoting supports commas, quotes and multiline fields.

Points accept three decimal places in the UI; storage uses integer milli-points. Do not treat CSV as a spreadsheet formula format: import it as text in spreadsheet programs.


## Version1.4 / format6 extensions

The public 1.3 APK accepts formats through5. Version1.4 writes StudyApp JSON format6 and accepts supported earlier published versions. Artifact acceptance is recorded in RELEASE_1_4.md. A workspace extension contains exams, audio descriptors/notes/playlists and immutable descriptive assessment revisions. Full history retains original attempt grade/result snapshots; later self scores are separate sequenced records. Binary ZIP version2 carries original audio/PDF files in addition to images; version1 remains readable. JSON has text, metadata and references, not the binary content. Use a portable ZIP for complete media backup; JSON import previews warn about absent files.

Question types add NUMERICAL, FILL_BLANKS, MATCHING, ORDERING and DESCRIPTIVE. Their definitions use numerical tolerances, labeled blanks with accepted answers, stable-ID matching lists/maps, a correct ID order, or a descriptive model/rubric. An optional context embeds a passage/case ID, title, text and kind. Grading version1 remains valid for original choices; new-type attempts use version2. Written responses without an assessment are pending and cannot claim Passed. Self-assessed derived results are labeled and original completion results remain accessible.

CSV continues to read the original nine-column version1 header. Export automatically uses version2 when structured types or a passage are present, adding one column:

```text
studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json,question_extras_json
```

Every row under that header has version2. question_extras_json is an object containing the optional numerical, blanks, matching, correctOrder, descriptive and context fields. It has the same definitions as the corresponding JSON question. Other choice columns remain present; structured questions use empty options/correct IDs except ordering, which uses its item options and an independent correctOrder list. Nested JSON must be RFC4180-quoted; multiline text and quotes round-trip. Use an app export as the exact template. Version1 cannot silently carry new types, and CSV does not carry quiz configuration or attempt/assessment history.

Minimal numerical question in a format6 study pack:

```json
{
  "format": "studyapp",
  "version": 6,
  "subjects": [{ "id": "science", "name": "Science" }],
  "quizzes": [{
    "id": "decimal-practice", "subjectId": "science", "title": "Decimals",
    "questions": [{
      "id": "three-tenths", "prompt": "Enter three tenths.", "type": "NUMERICAL",
      "numerical": { "expected": "0.3", "absoluteTolerance": "0", "relativeTolerancePercent": "0" }
    }]
  }]
}
```

Numerical input uses bounded finite decimal/scientific notation. Fill comparisons use NFC, collapsed whitespace and optional case sensitivity. Optional partial credit applies to matching, ordering and blanks as well as the existing multiple-choice policy. Word targets guide descriptive responses; they do not automatically assign correctness. See ASSESSMENT_POLICY.md for exact rules and preservation guarantees.
