# Revispring 1.4 — phone acceptance checklist

Use the final APK and checksum identified in RELEASE_1_4.md. Earlier private checkpoints do not establish final acceptance. This checklist covers hardware, OEM and personal-content behavior that emulator tests cannot establish.

## Before installing

1. In your current app, export a full-library ZIP to a folder outside the app. Keep a second copy. JSON alone does not include image/audio/PDF bytes. Finish or explicitly save private authoring drafts; private editor/AI work and API keys are excluded from backups.
2. Install the new APK as an update if Android accepts its signature. Do not uninstall to work around a signature conflict while your data lacks a verified backup. A future Play-signed version may need explicit export/import.
3. Check Settings > About for version 1.4.0. Confirm existing subjects, chapters, content and attempts remain present. Turn on airplane mode for ordinary study tests.

## First 15 minutes

For disposable examples, open Settings > Getting started & examples > Add sample study library > Add examples. The new Explore Revispring subject includes Try every question type, cards, linked notes, a revision sheet and Q&A, without fabricated completed history.

- Open a long note, change reading size/spacing/serif and enter focus reading. Check light Sky, dark and AMOLED, keyboard appearance and your normal system font size. No text or action should be clipped.
- Open a subject/chapter, search an answer or tag, pin an item and follow an internal note link. Return with Back; the current screen and entered text should be sensible.
- Run a small quiz with single/multiple-choice, true/false, numerical, fill, matching, ordering and descriptive responses. Confirm skipped answers, negative marking, hint penalties and configured feedback/timers. Numerical tolerances follow the author’s settings. Written responses require self-assessment; they are not automatic objective grades.
- Reveal/rate flashcards; try typed, reversed, cloze, templates and an image mask if present. Confirm the next due time and review counts change once.
- Start editing a note, question or card, switch away and rotate. Keep/resume the draft, undo/redo, save, then reopen. Saved text must match. Do not test force-stop on irreplaceable unsaved material.

## Notifications and interruption

- In Settings > Permissions, try refusing notification/microphone permissions first. Reading and ordinary study must remain available. Grant each only through its related action.
- Start a short focus timer. Lock the screen and background the app; verify completion notification, tap destination and no duplicate alert. Repeat with a break timer. Check notification sound/vibration and system notification-channel controls. Timer-completion alerts apply to focus/break sessions; test quiz deadlines and interrupted-attempt recovery separately.
- If you want precise timer completion, follow the optional precise-alarm explanation and system setting. Battery optimization/OEM policies can delay background work; record actual delays.
- Set a small due-review reminder outside quiet hours. Check pause/snooze, subject/chapter exclusions, daily review limits and notification toggles. Paused or archived material must not reappear as an unwanted reminder.
- Interrupt a quiz and focus session, reopen the app and check recovery rather than an unexpected new attempt/session. Test an ordinary process eviction after saving; Android Settings > Force stop additionally suppresses scheduled work until reopening.

## Audio, PDF and real imports

- Record a disposable audio note. Check microphone refusal and grant, actual audibility, playback speed, seek, bookmarks and resume.
- Make a two-track playlist in a chapter. Reorder it, play through a track boundary, lock the phone, use headset/media controls and switch apps. Confirm there is no overlapping playback and the saved position is plausible.
- Import a small Markdown note, an Obsidian/Notion Markdown ZIP with relative images/links, a common Anki .apkg and a PDF that you own. Review warnings before committing; unsupported source features must be disclosed. Check offline images, maths, original Anki tags and search.
- Open a PDF, navigate pages, add a bookmark/annotation, select a supported passage and create content. Check the printable export with Android’s print preview. Password-protected/scanned/unsupported documents may need another reader or manual text entry; no OCR is promised.
- Export a selected ZIP containing sample media. Restore into a separate disposable subject/library only after preserving your backup. Check content, media and optional history. Avoid restoring over your only live library merely to test.

## Recovery, customization and launcher

- Duplicate disposable content and confirm the copy has independent progress. Delete a disposable note to Trash and restore it. Test permanent removal only on expendable examples; it explicitly skips recovery.
- Try custom accent/AMOLED and large system text. Check portrait/landscape, Back gestures, keyboard closing and talkback labels/focus if you use TalkBack.
- Add the widget to your actual launcher. Counts are private/off by default. Enable counts, then disable again; the launcher must stop showing them. Review and Today shortcuts should open the correct destinations.
- Review the calendar, exam plan, goals and local analytics after a few sessions. Self-ratings and objective quiz accuracy must stay clearly distinguished. Recommendations are bounded suggestions, not guaranteed learning outcomes.
- Choose an external automatic-backup folder if desired. Check that the next backup completes and older retained copies remain readable. Revoked folder access must produce a useful error without deleting the last good backup.

## Optional AI only

Ordinary use needs no account/key/network. If you choose AI, use a newly created personal provider key and never reuse exposed credentials. Meet the provider’s eligibility rules and inspect its current terms/limits. Enable AI, review selected outgoing text/profile, explicitly send one small request and review the output before saving. Try cancellation and offline/error handling. The app must not send the entire library, retry invisibly, charge through a developer account or replace historical grades. Forget the key when finished; generated content may be factually wrong even when structurally valid.

## Report a problem

Send: phone model, Android version, app version, installation/update path, permission/battery settings, exact steps, expected behavior, actual behavior and whether repeatable. Include a redacted screenshot only for visual issues. Never include API keys, signing material or private study files. Mark data loss/crashes/incorrect grading first; keep your original backup untouched.
