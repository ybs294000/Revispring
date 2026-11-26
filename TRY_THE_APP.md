# Try Revispring 1.3 beta

Install `artifacts/candidates/1.3.0/Revispring-1.3.0-beta.apk` on Android 8.0 or newer. This is a minified, development-signed APK for feedback, not a Play-signed distribution. The older 1.2 fallback is preserved separately. Follow Android's normal installer prompts; do not disable Play Protect or antivirus software.

An existing same-key 1.2 installation can update without uninstalling; both emulator upgrades retained their study collection counts. Back up important data first. Do not uninstall to work around an update error before exporting a bundle with images. Uninstalling clears private study data. A future Play-signed installation may use a different key and need backup/re-import.

All conveniences are unlocked and purchases are disabled. No account or Internet permission is required. There is no backend, advertising, analytics or AI service.

## Useful checks on your phone

1. Create a subject/unit or choose the optional science sample. Complete a quiz, leave midway, reopen and inspect answers/results/retry.
2. Create flashcards/notes, attach an image, preview a formula and reopen after an app restart. Import a Markdown/image ZIP or supported Anki package; read its preview/warnings before confirming.
3. Change Recall schedules at a subject, unit or item; try pause, inheritance, fixed days/weekdays and separate reminders. Saved progress should remain intact.
4. Enable optional timer alerts, allow notifications and precise alarms if offered, then test a short focus timer from the home screen. Quiet hours apply. Android force-stop prevents background delivery until reopening; OEM battery rules may delay work.
5. Export a full bundle with images and restore it. Try optional automatic backups in a new folder; the app verifies the new file before retaining only its managed copies. Keep backups outside the app before uninstalling.
6. Try presets and bulk moves, dark/light palettes, large system text, landscape and your keyboard. At 150% text and above the bottom Navigate button provides all destinations.

For a problem, record screen, steps, expected/actual result, Android/device model and app version. A screenshot is useful for a visual issue; there is no need to capture every screen.

## Evidence and limits

180 core tests and 145 Android cases on each API26/API37 emulator pass, with zero failures/errors/skips. Debug/minified APK/AAB builds, signatures and 16-KiB alignment pass. The final APK's runtime/visual checks and hashes are recorded in docs/RELEASE_1_3.md; detailed logs are referenced by docs/VERIFICATION.md. Tests cover scoped recall, grading, interruptions, imports, migration, history/media retention, real local folder access and a 10,000-card benchmark.

This does not replace your physical-phone/OEM/TalkBack acceptance. Compatibility is bounded; unsupported Anki add-ons/audio/video, arbitrary scripts, full Notion databases and Obsidian plugins are not implemented. See the format documents. Audio playlists and BYOK AI remain later ideas.

No Play publication or live billing is claimed. Production signing, account/listing/privacy/testing/review and real purchase license tests remain owner-controlled gates.
