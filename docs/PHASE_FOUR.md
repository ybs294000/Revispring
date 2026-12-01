# Library tools and backup automation

Reusable exam presets, bulk collection actions and automatic backups provide repeatable study and data-management workflows.

## Exam presets

Named presets store validated quiz configurations. Editing detects stale values and duplicate names. Starting a quiz copies the chosen configuration into the attempt snapshot, preserving historical grading even when a preset changes later.

## Bulk actions

Explicit selection supports moving collections between chapters and confirmed deletion. Operations validate the current selection and commit atomically. Existing attempts, review evidence and unchanged schedules are preserved.

## Automatic backups

Backups are optional and disabled by default. Android's document picker grants access to a chosen folder. A new managed backup is read back and verified before retention removes older app-created files. Unrelated files and the last verified backup are protected. Folder grants and credentials are excluded from portable packs.

See [storage maintenance](STORAGE_MAINTENANCE.md), [content recovery](CONTENT_RECOVERY.md) and [verification](VERIFICATION.md).
