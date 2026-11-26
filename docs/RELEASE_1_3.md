# Revispring 1.3.0 unlocked beta — delivered

Date: 2026-11-26. Android 8.0+ (API 26). [Public download](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.3.0-beta.1) · [APK](https://github.com/ybs294000/Revispring-beta/releases/download/v1.3.0-beta.1/Revispring-1.3.0-beta.apk). This is a tested sideload beta, not a Google Play publication.

## Artifact

- APK: `artifacts/candidates/1.3.0/Revispring-1.3.0-beta.apk`, 5,064,746 bytes.
- SHA-256: `7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9`.
- Version 1.3.0, code 4; development signature. Purchases disabled; Play SDK excluded; no INTERNET or BILLING permission.
- Unsigned AAB: `artifacts/candidates/1.3.0/Revispring-1.3.0-unsigned.aab`, 7,856,745 bytes; SHA-256 `9d484992aa966c5f4384e1cdb2a1835e537a0b8c0c42fd68be1477f1714e9062`.
- Compiled application source: `9e4aa43` (Kotlin source tested at `775c413`, followed only by the release JNI keep rule). Later documentation/tooling commits do not change the APK.

The installed APK bytes on both emulators exactly match this hash. Signature and 16-KiB ZIP/native alignment passed. All 12 native libraries across four ABIs retain 16-KiB ELF load alignment. GitHub's asset digest and an anonymous download match the same APK. The source and signing keys were not uploaded. The original public 1.2 release/assets remain unchanged, including SHA-256 `803a0869b78283ea8b8f87a8d49efcb1e34f39ed0e6efa0609ea5d6953b03c01`.

## Included scope

Subjects and chapters/units contain quizzes, flashcards, notes/sheets and Q&A. Quizzes support all three accepted objective types, marking/hint penalties and overrides, optional timers, shuffling/feedback, persistent attempts, immutable history/review/retry. Review schedules support inherited adaptive, fixed-day and weekday recurrence, pause, separate reminders, quiet hours, snoozing and durable deduplicated digests. Focus/break alerts, reflections and next-day plans persist.

Rich content includes offline maths/chemistry, validated raster/plain SVG images, authoring/inspection, full and selected image bundles, common Obsidian/Notion Markdown ZIP patterns/internal links and common legacy/current Anki packages with explicit scheduling choices and original provenance. Unsupported formats/constructs are surfaced; arbitrary Anki add-ons/scripts/audio/video, general LaTeX engines and full Notion database/Obsidian plugin parity are not claimed. Audio playlists and BYOK AI remain later ideas.

Named exam presets, atomic stale-safe bulk tools and optional verified automatic backups are unlocked. Conservative cleanup protects history and persistent editor/import image pins. Decks/CSV support 10,000 cards within byte limits. No backend, account, ads, analytics or owner-funded AI service is introduced. Separately configured purchase preparation is compile-checked; beta/free builds exclude its SDK and cannot charge.

## Tests and exact-APK acceptance

- **180 JVM tests and 145 Android cases on each API26/API37 emulator**, zero failures/errors/skips. Actual XML was checked independently; no empty run counted. API37 uses 16-KiB pages.
- Debug, minified release and unsigned AAB build passed. Debug lint: zero errors, eight reviewed compatibility/tooling/style warnings; release vital lint passed.
- Official Anki independently reimported the actual Android legacy/current/progress exports from both devices: eight original GUID notes, 13 correctly rendered cards, exact fields/media and explicit progress/pause behavior.
- A 10,000-card/10,000-schedule fixture survived Room close/reopen, edit without progress reset, full ZIP backup/readback and cleanup on both devices. JVM JSON/CSV/queue verification retained every ID. Timings are in STORAGE_MAINTENANCE.md/VERIFICATION.md.
- Actual in-place 1.2→1.3 installs retained visible collection counts on both emulators. Initial cold launch measured 843 ms on API26 and 1,142 ms on API37; these are emulator observations, not phone guarantees.
- The final signed APK passed physical-input single/multiple/true-false scoring, saved-answer process death, flashcard authoring/rating recovery, focus pause/restart/resume/finish and real Downloads-provider v5 JSON export/re-import on both devices.
- The final APK imported modern compressed Anki packages and Markdown/image ZIPs through the real system picker on both devices. Its actual compressed APKG export was independently imported by official Anki with the original GUID, correct maths and exact PNG.
- API37 delivered a real one-minute timer alert after background process death; tapping opened the saved session. Real permission denial consumed a completion without posting or replay after regrant.
- The final APK created a full backup through the real API26 folder picker and production read-back verifier. Independent inspection confirmed v5 content/history/Anki data and three checksum-exact images. Earlier real API37 folder tests cover restart-persisted grants, retention and unrelated-file preservation.
- Limited visual inspection verified dark/Forest and light/Sky note readers with painted SVG, equation and internal link. An early capture before stable paint was incomplete; reopened/settled content rendered correctly. Existing native tests cover enlarged text/landscape and image inspection. Phone/OEM/TalkBack acceptance remains external.

## Important findings fixed before delivery

Actual minified Android8 Anki import exposed native JNI field lookups broken by shrinking, despite passing debug tests. The final APK keeps zstd classes/members unchanged; compressed import/export now passes. The initial SHA-256 `622213...` APK was replaced locally and never published.

Physical test helpers needed additional Settings scroll range and actual provider-file verification instead of relying on a transient success snackbar. A backup status was initially below the fold; scrolling and inspecting the actual ZIP confirmed success. These test-observation failures were not counted as passing checks. Native benchmark/helper JUnit declarations and the AGP Kotlin source-directory DSL were corrected before their final passing runs. Detailed evidence remains in VERIFICATION.md.

## Main changes and decisions

The independent engine owns grading/scheduling, recall policies/notification planning, bulk receipts/presets/retention, signed-receipt validation and rich/Anki portability. Android data adapters provide additive Room schema 5, coherent snapshots/chunks, private media/leases, imports/exports and verified backups; feature UI stays under features and worker/alarm adapters under core. Explicit noBilling/playBilling Kotlin source directories isolate the store SDK. ADRs 024–033 in ARCHITECTURE.md explain these choices.

New scripts package candidates without overwriting 1.2, count actual XML, independently verify Android Anki exports and exercise physical input/file pickers. No production key, credential or absolute SDK path is committed.

## Commands and retained evidence

```powershell
.\gradlew.bat :engine:test :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease --console=plain
python scripts/verify_test_results.py --expected-devices 2 --min-device-tests 145 --min-engine-tests 180
.\scripts\package_candidate.ps1 -SkipBuild
```

The full run took 14m19s. The subsequent release-only JNI rule rebuild passed in 3m6s; Kotlin/debug behavior was unchanged and the exact fixed APK was rechecked. The paid source set separately passed `:app:compileReleaseKotlin` with an ephemeral valid RSA public key; this invokes no live purchase.

Evidence: `artifacts/verification/revispring-1.3-full`, `revispring-1.3-final`, `revispring-1.3-input`, `revispring-1.3-upgrade`, `revispring-1.3-final-backup`, `revispring-1.3-visual`; final receipts/signature/checksums/publication record are beside the candidate APK. Intermediate failure logs are retained locally. GitHub release ID: 459303938.

## Owner-controlled production gates

Physical-phone/OEM/TalkBack/content-provider acceptance; final identity/store assets and privacy contact/policy; owner production upload signing; Play account verification, applicable closed testing/review and authorized upload. Real purchase/pending/ack/refund/restore license tests must precede enabling sales. Client-only purchase verification is weaker than a backend and cannot discover offline refunds until a successful Play query. Keep the free fallback until those sales gates pass. No Play upload or live paid purchase has occurred.
