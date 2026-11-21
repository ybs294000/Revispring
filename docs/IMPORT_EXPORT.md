# Portable formats v1

JSON envelope: `format: "studyapp"`, integer `version: 1`, arrays `subjects`, `chapters`, `quizzes`, `attempts`, `reviews`, `reviewLogs`, optional `preferences`. Export from Settings creates a complete backup; quiz export creates a content-only pack with its subject and optional chapter. No StudyDesk/Flutter schema compatibility is claimed.

IDs must match `[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}`. Generate UUIDs for new records. IDs are stable across exports. Question IDs must be globally unique within the library. Option IDs must be unique within a question. Historical attempt snapshots are independent from editable source questions.

Import merges identical records by ID, rejecting the whole database import if any ID refers to different content. It is intentionally not an overwrite/restore-current-version operation. Import into a clean installation to restore a backup that conflicts with modified local data. Back up current data first. Preferences are restored only when explicitly selected; DataStore preference restoration is separate from the Room data transaction.

Files are UTF-8 with a 20 MB limit. Unsupported versions, unknown JSON properties, malformed CSV, orphan references and invalid grading rules are rejected before persistence. Quiz CSV supports a maximum of 2000 questions. Empty quizzes can be authored but cannot be started.

CSV columns, in order:

```text
studyapp_csv_version,id,type,prompt,options_json,correct_ids_json,explanation,hint,marking_json
```

Version is `1`; type is `SINGLE`, `MULTIPLE` or `TRUE_FALSE`. Options JSON is an array of `{ "id": "...", "text": "..." }`. Correct IDs JSON is an array of option identifiers. Marking JSON is optional and contains integer milli-points: `{ "correct": 1000, "wrong": -250, "hintPenalty": 0 }`. Blank marking inherits quiz defaults. Export a quiz as CSV for a correctly quoted template. CSV carries question definitions; quiz configuration and history require JSON. Standard RFC4180 quoting supports commas, quotes and multiline fields.

Points accept three decimal places in the UI; storage uses integer milli-points. Do not treat CSV as a spreadsheet formula format: import it as text in spreadsheet programs.
