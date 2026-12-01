# Revispring 1.4 screenshots

Authentic, unedited captures from the signed, minified 1.4.0 APK. Synthetic example content is used throughout; these are running Android screens, not mockups.

APK SHA-256: `5716067cf437fea49238117f77c51ecadff3ff301dc33ed52e0adf52e184ae93`.

| Capture | Device context | Visual review |
| --- | --- | --- |
| [Quiz](quiz-light.png) | Android API 37 emulator, 1080 × 2400, system font scale 1.0, light appearance | Prompt, radio choices, hint, progress and navigation fit without overlap. Content has priority and the app name is not repeated in the header. |
| [Exam plan](exam-plan-light.png) | Android API 37 emulator, 1080 × 2400, system font scale 1.0, light appearance | Budget, selected weekdays, 120-minute proposal and both dialog actions fit. Longer task labels wrap; no clipped controls or overlapping text observed. |
| [Dark focus reading](notes-dark-large-text.png) | Android API 26 emulator, 1080 × 1920, system font scale 1.3, Sky dark appearance | Readable headings/body and exit control; coherent dark system bars. Text wraps within the page and continues in its scroll viewport without overlapping controls. |
| [PDF reader](pdf-page-light.png) | Android API 37 emulator, 1080 × 2400, system font scale 1.0, light appearance | Rendered page 2 and saved bookmark remain visible after process restart. Text, enabled/disabled page controls and system bars are readable; no clipping or overlapping controls observed. |

Emulator captures do not establish physical display rendering, TalkBack behavior or hardware audio quality. See [phone acceptance](../../PHONE_TEST_1_4.md).
