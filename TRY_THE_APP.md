# Revispring phone testing checkpoint

Install `artifacts/Revispring-LATEST-test.apk` (same APK as `Revispring-1.2.0-test.apk`; the older `StudyApp-LATEST-test.apk` link is also refreshed). This is the minified release build signed with the local development key for phone testing, not a Play-signed distribution build. Android 8.0 or newer is required. Transfer the APK to your phone and allow installation from your chosen file app when Android asks.

The previous StudyApp test installation should update without clearing data if it uses the same application ID and key. Export a JSON backup first if you have important existing study data. Do not uninstall to work around an update error before backing up; uninstalling removes local data.

## What is included

Subjects/chapters; single-choice, multiple-choice and true/false quizzes; grading and hint penalties; timers; saved attempts, results and retry; flashcards; notes and revision sheets; Q&A recall; scheduled revision; focus/break/stopwatch sessions; reflections, plans, notification settings and local import/export. Sky/Forest colour palettes, light/dark/system appearance and an optional permissions guide. No accounts, network access, ads, purchases or AI. Pro/BYOK/images/Anki are discussion items for later releases.

## Useful phone checks

1. Create a subject and quiz, or load the optional science sample. Try a quiz, leave midway, reopen it and check the saved answers and result review.
2. Create your own flashcard/note. Try Review and the independent revision settings.
3. Start a short focus timer. Enable timer-completion notifications in Settings, permit Android notifications, and allow precise timer alerts if offered. Return to the home screen and check its alert. Quiet hours apply. Swiping away/ordinary process death is supported; Android force-stop prevents background delivery until reopening.
4. Export a JSON backup using Settings and confirm you can select it again for import. Keep the backup outside the app before uninstalling/changing phones. Conflicting content IDs are rejected instead of silently overwritten.
5. Try dark mode, larger system text, landscape and your normal keyboard. Tell me where content feels cramped or controls are hard to find.

For each issue, record the screen, steps, expected/actual behavior, phone/Android version and app version. A screenshot is useful for a visual issue; no need to capture every screen.

## Verification checkpoint

Core engine: 62 tests passed. Android integration/UI: 69 tests per emulator on API26 and API37 passed, zero failures/errors/skips. Debug/release APK and AAB builds passed; fresh lint: zero errors and one reviewed compatibility warning. Real background timer delivery after process death, notification tap-through, permission denial/no replay and file-picker smoke passed. Eight representative final APK captures cover light/dark themes, permission explanations and 200% navigation. See docs/PHASE_THREE_DELIVERY.md for the evidence and practical limits.

At system text sizes of 150% and above, use the bottom **Navigate** button to open all five destinations. This keeps navigation labels readable without shrinking your chosen font size.

The first public release still requires your phone acceptance, final identity/branding, production signing and Play account/testing/listing steps. The early APK beta is published at https://github.com/ybs294000/Revispring-beta/releases/tag/v1.2.0-beta.1 . No Google Play upload or publication has occurred.
