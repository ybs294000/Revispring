# Revispring 1.2 historical release report

This report records the1.2 artifact and its verification. Current features and release identity are documented in PRODUCT_SPEC.md and RELEASE_1_4.md.

## Scope and behavior

Release1.2 hardening includes timer-completion notifications. Focus/break alerts have an independent opt-in setting and channel, current permission/quiet-hour checks, durable handled state, pause/resume/manual-finish protection and navigation to the saved session. Timers are reconstructed from stored intervals; native alarm delivery uses precise access when permitted, with an inexact fallback and WorkManager recovery. See TIMER_NOTIFICATIONS.md for the at-most-once posting tradeoff and Android limitations.

Quiz and learning writes now share cross-content ID checks, including blank note drafts. Quiz edits preserve unchanged progress and reset changed questions; old attempts cannot rate changed content or overwrite newer revision progress. Quiz reviews enforce active subjects/current switches/quota, reject stale content/state and deduplicate action IDs. Completed attempts are immutable.

Import previews clear prior candidates, publish only the latest request and accept UTF-8 BOM. Overlapping operations retain an accurate busy state. Keyed save/start actions prevent duplicate callbacks. Untimed quiz attempts no longer incur no-op timer writes/validation. Reflection and editor discard prompts survive recreation; toolbar Back respects those guards. History/rating controls wrap at large text sizes.

JSON format **3** includes timer alert fields and accepts StudyApp formats 1/2. Restoring finished timers consumes pending historical alerts; unfinished timers retain their deadline. SQL database schema remains **2**, with the existing tested schema1→2 migration intact. No backend, AI, auth, ads, analytics, new dependency or publication was added.

## Artifacts

Revispring version 1.2.0, versionCode3, minSdk26, targetSdk37. Original 1.0/1.1 artifacts remain untouched.

| File under ignored artifacts/ | Bytes | SHA-256 |
|---|---:|---|
| Revispring-1.2.0-test.apk | 2276634 | `803a0869b78283ea8b8f87a8d49efcb1e34f39ed0e6efa0609ea5d6953b03c01` |
| Revispring-1.2.0-unsigned.aab | 5650706 | `608ef30bbd4186743af6e3f5546fd45adf98bc111797efcd35591d393bd7c09d` |

APK contains minified release code and is signed with the existing local Android debug key outside Git, for testing. Signature verification passed. Bundle is unsigned as confirmed by jarsigner. APK metadata confirms version/minimum/target; no Internet permission is requested; user-granted SCHEDULE_EXACT_ALARM supports precise timers, with no restricted USE_EXACT_ALARM permission. Production identity/upload signing and Play publication remain user-controlled release steps. Hash manifest: artifacts/checksums-1.2.0.json.

## Automated results

**62 JVM engine tests** and **69 Android tests on each of API26 and API37** passed: 138 Android executions, no failures/errors/skips. The independent XML verifier confirmed counts. API37 uses 16 KiB memory pages. Existing quiz, migration, storage, history, portability and study-workspace tests remain in the suite.

New coverage includes cross-content collisions/rollback, changed/renamed/shuffled questions, stale and duplicate reviews, old-attempt completion, archival/preferences/quota, immutable attempts, date/counter bounds, BOM and stale file previews, counted operations, duplicate-save navigation, discard/reflect interruption, 200% text, landscape draft preservation, timer policy/concurrent claims/restore, WorkManager posting/suppression/pending intents/early retry/deduplication/pause cancellation.

Debug, minified release APK and unsigned AAB builds pass. Fresh debug lint passes with **0 errors and 1 reviewed UnusedAttribute warning**, for the predictive-back attribute ignored below API33. A redundant resource qualifier/empty folder was removed; fresh lint confirms that warning is resolved. Release vital lint passes. No lint baseline or suppression was added.

An actual API26 upgrade from installed 1.1.0 to 1.2.0 preserved the existing subject and both previously created flashcard decks. Before/after UI hierarchies and deck names are retained in ignored artifacts.

Release emulator smoke passed on API26 (quiz/flashcard persistence, focus intervals, real Downloads backup export/import). API37 delivered a real one-minute alert after process death, opened the completed session, and consumed a denied alert without replay after regrant. The final branded APK is packaged; the exact-artifact timer recheck is recorded below.

## Commands and evidence

```powershell
.\gradlew.bat :engine:test :app:assembleDebug
.\gradlew.bat :engine:test :app:connectedDebugAndroidTest
.\gradlew.bat :engine:test :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease
python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 69 --min-engine-tests 62
python scripts/adb_smoke.py --serial emulator-5556 --app-id com.studyapp.android --workspace --documents
python scripts/adb_smoke.py --serial emulator-5558 --app-id com.studyapp.android --workspace --documents --timer-alert --from-stage timer
./scripts/package_test.ps1 -SkipBuild
.\gradlew.bat :app:lintDebug --no-parallel --max-workers 2 --console=plain
```

Also executed ADB package/page-size checks, `install -r`, before/after upgrade UI capture, local APK signature verification, unsigned-bundle verification and metadata/permission inspection. No keys or credentials were committed. Final combined build/test log: release-acceptance-final.log. Raw logs, JUnit/build outputs, provider test files and binaries are ignored by Git.

Test development corrected an early UI click wait, dialog-versus-editor Cancel matching and the expected reading-screen return after Save. An app-op-based permission probe did not reliably represent runtime notification blocking; real permission revocation is exercised externally because it can kill the instrumented target process. It is not reported as a passing instrumentation test. A stale ordered-broadcast case and native pending-alarm cancellation checks extend the Android timer suite; precise-access navigation has UI coverage.

## Decisions and files

ARCHITECTURE.md ADR014–018 records review consistency, durable timer claims and interruption/accessibility choices. TIMER_NOTIFICATIONS.md documents delivery semantics and official Android guidance. PHASE_THREE_FILES.md lists created and modified files. Candidate tag: v1.2.0-rc.1.

## Remaining acceptance

Review on the user's physical phone, including TalkBack, OEM battery behavior, visual design and desired document providers. Automated provider coverage uses local Downloads, not every cloud provider. Android may defer background work; force-stopping a package prevents background delivery until reopening. Phone acceptance, application identity/branding, user-owned upload signing, listing/privacy materials and applicable Play testing/review remain publication gates. No Play upload occurred. The existing IDE still needs an AGP-compatible update for IDE sync; CLI builds work. This does not prevent installing the APK.

## Appearance and permission changes

Release polish adopts Revispring, an original adaptive/monochrome book icon and independent Sky/Forest palettes with system/light/dark appearance. The repeated app-name bar is removed. A compact Back/Save & exit control remains on detail screens. An optional permissions page explains notifications, precise timer access and the document picker; entering it does not request permissions or turn on reminders. Existing app IDs and interchange IDs are preserved for upgrade/backup compatibility.

A preliminary name search found no matching indexed study app; direct Play search was inaccessible and trademark availability is not guaranteed. BRANDING.md records the research limits. This historical1.2 build predates the later rich-content and optional-AI expansion.

Visual inspection found cramped navigation labels at 200% system text. The fix uses a labelled bottom navigation menu at >=150%, preserving full font scaling. The full suite includes this path. An earlier API26 note-flow test timed out while seeking an uncomposed lazy-list card: note saves now clear focus, and the test explicitly verifies the saved record and scrolls to its card. The corrected full 69-test suite passes on both devices. No failing run is counted as a pass.

## Final visual review

Eight representative final-release emulator captures cover Sky/light Library, subject, quiz, Settings and permissions, plus Forest/dark Today and History at 200% text with the navigation menu closed/open. The changed enlarged-text controls were visually rechecked: labels fit, all destinations remain readable and the repeated app title is absent. Quiz content and primary controls remain unobstructed. Captures are under ignored artifacts/visual-final; portrait visual inspection supplements automated landscape draft/control tests, not physical-phone or TalkBack acceptance.

The packaged APK is available as artifacts/Revispring-LATEST-test.apk and artifacts/Revispring-1.2.0-test.apk. The earlier StudyApp-LATEST-test.apk alias is refreshed to the same bytes. Reproduce packaging using scripts/package_test.ps1; production keys are never used. See TRY_THE_APP.md.

Final logs: release-acceptance-final.log (62 engine / 69 per-device tests and all builds), revispring-final-lint.log (fresh one-warning report), revispring-final-visual.log (eight final APK captures), revispring-final-timer.log (exact-APK background delivery and permission probe). Independent counts were checked with scripts/verify_test_results.py. No test was skipped.

## Exact packaged APK acceptance

All three final API37 probe stages passed on the packaged APK whose SHA-256 is listed above: one-minute timer persisted and the background process was actually killed; a naturally delivered alert opened the saved completed session; real Android notification denial consumed the due completion and did not replay it after regrant. The notification key is shell-quoted in the harness; an earlier harness failure to read a pipe-containing key is not an application delivery failure and was corrected before these passing results.

The final APK signature, Revispring label, version/minimum/target SDK and unsigned bundle state were checked again after packaging. The latest and versioned APK hashes match. Test emulators are stopped after verification to release memory; their virtual-disk test data is preserved.
