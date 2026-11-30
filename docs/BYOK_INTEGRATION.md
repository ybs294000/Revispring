# Optional BYOK AI — Groq integration, 2026-11-29

Status: implementation and verification in progress. Do not claim live-provider success without an actual user-owned key and an explicitly approved request.

Ordinary study remains offline. Optional AI is off by default, requires an eligible adult's own Groq account/key and an explicit review/send action. No app account, shared developer key, paid backend, provider auto-upgrade or automatic model fallback is added. Provider availability, free quotas and billing are controlled by the user's account; the app cannot guarantee free usage for a paid account.

## Provider choice and primary references

- [Groq free-plan rate limits](https://console.groq.com/docs/rate-limits): GPT-OSS 20B/120B have listed free-plan quotas; exact account limits may differ.
- [Groq billing](https://console.groq.com/docs/billing-faqs): a payment method is required to upgrade to Developer billing. Keep a Free account when avoiding provider charges.
- [Groq structured outputs](https://console.groq.com/docs/structured-outputs): GPT-OSS 20B supports strict JSON schema output.
- [Groq API reference](https://console.groq.com/docs/api-reference): fixed HTTPS chat-completions endpoint.
- [Groq data handling](https://console.groq.com/docs/your-data): inference is not retained by default, with stated reliability/abuse exceptions and account data controls. Do not promise zero retention on the user's behalf.
- [Groq service agreement](https://console.groq.com/docs/legal/services-agreement): API access is 18+; gate only optional online AI, leaving ordinary study accessible.
- [Google Gemini terms](https://ai.google.dev/gemini-api/terms): Gemini's terms prohibit clients directed toward or likely accessed by under-18s, and restrict free-client availability in certain regions. Gemini is therefore not included in the general student build. Its free tier's training/human-review terms are another reason not to assume interchangeable provider privacy.

Research supersedes the earlier OpenAI-first preparation note. Groq's model name `openai/gpt-oss-20b` identifies hosted open model weights, not an OpenAI API account or ChatGPT subscription entitlement.

## Boundaries

Keys/settings use Android Keystore AES-GCM authenticated encryption and AtomicFile storage in noBackupFilesDir. Keys never enter Room, DataStore study preferences, exports, backup bundles, saved-state Bundles, logs or outgoing prompt text. The Authorization header goes only to the fixed Groq HTTPS endpoint. Redirects, arbitrary endpoints, automatic retries, tool calls, web grounding and file uploads are excluded.

Requests contain the instruction and explicitly selected individual note/question/card/Q&A text only. Preview freezes exactly what is sent; selecting an existing note for revision includes its text in that preview. There is no automatic library traversal, backlink expansion, OCR, transcription or binary attachment upload. Plaintext private AI work stays on-device outside backups; it must be saved to the library to enter a normal backup.

Generation supports quizzes (all eight engine question types), flashcards, Q&A, notes, revision sheets, explanations, advisory answer feedback and existing-note revision. Model output is untrusted: byte/depth/version/schema/content limits and canonical engine validation apply before a preview can be saved. Stable IDs are assigned locally. Advisory evaluation never edits attempts, scores or assessments. Existing-note revision checks a frozen source hash; a changed/removed source can be rescued as a new note.

Canonical generated content and its bounded request-bound receipt commit in one Room transaction. Replays must not create duplicates or overwrite later edits. Interrupted network work is never resent automatically. Adding Internet permission requires updating privacy/permission text and the release packaging verifier; rich-content WebViews must retain explicit network blocking.

## Local study profile

A provider key authenticates the account; it does not import ChatGPT memories, conversations or subscription benefits. Optional level/course/exam/language/explanation-style/goals/instructions are stored in normal local preferences. Full backups containing preferences include this profile, but never the separately encrypted key. Each request defaults to excluding the profile. The user's Include my study profile switch copies its current text into the frozen send preview; editing the saved profile later does not alter an already reviewed request. Neither progress history nor inferred preferences are silently appended.

## Verification in progress

The 2026-11-29 byok-profile-tests-build JVM run passes 340 tests, including eleven AI engine checks. Debug and test APK assembly succeeded; lint was still running when this entry was written. Native tests have compiled but have not yet been executed for this implementation.

Pending native acceptance covers real Keystore ciphertext/reopen/tamper, private file recovery, fixed HTTPS/header/redirect/byte/UTF-8/cancellation behavior, selected-only context, profile opt-in, explicit send, model changes, transactional rollback, source conflicts, receipt replay and late cancelled responses. Provider responses are simulated. No live Groq account/key request, real billing, physical-device acceptance or final minified APK acceptance is claimed. UI/rotation/visual checks and the remaining full Phase Six inventory are still required.

The initial build completed successfully (lint: 0 errors, 12 warnings). Initial API26 native execution ran 14 checks and failed three: explicit discard left an interrupted `.new` file under the older platform AtomicFile implementation, and two transport assertions observed completion before connection cleanup. The owned pending file is now explicitly removed on discard/forget; success/error transport completion disconnects first, and the cancellation check awaits bounded asynchronous worker cleanup. These fixes and the new UI checks are awaiting a fresh build/device run; the failed run is not acceptance evidence.

The user subsequently requested a real provider check. No `GROQ_API_KEY` exists in the process/user environment. A local user-owned Free key has been requested without asking the user to paste credentials into chat. Live acceptance remains required and pending that key; continue all independent implementation/tests in the meantime. Use synthetic study text only and retain no key in evidence.

The user chose to continue other work with the live test pending. The corrected implementation now passes 17 native/UI checks on each API26/API37 emulator, with zero failures/errors/skips: artifacts/verification/byok-ui-native-final. The 340 JVM tests still pass. All fourteen storage/transport/repository checks pass, including preservation of a nonempty finished descriptive attempt and an existing assessment revision during advisory AI feedback. Three UI tests exercise real normal-activity recreation, secure unsaved-key loss on recreation, explicit selected-context send/save, private invalid-output retention and profile opt-in/frozen preview.

An initial UI test wrapped the app composition to inspect saved-state registrations and incorrectly expected its synthetic wrapper to restore the normal navigation tree after recreation. Inspection and normal-activity recreation are now separate tests. This was a test-harness correction; the preceding failed run is not acceptance evidence.

Two raw API37 Sky/dark captures were inspected (send preview and saved-result state). Reviewed source text, model, disclosure and explicit send action are readable. The header is partly offscreen at the preview's scrolled position, rather than clipped at scroll origin. The saved-result screen needs a direct open-content action; that usability follow-up, final lint after the browser fallback, broader regression and final minified acceptance remain pending. No live provider call is claimed.


Final local checkpoint: see the 2026-11-29 optional-BYOK entry in VERIFICATION.md. The direct open-content action, visible numerical/typed/keyword preview metadata and strict private UTF-8 decoding now pass the expanded 18-check-per-device suite. Lint passes with zero errors and twelve warnings. Live-provider acceptance and full remaining Phase Six work are pending.


## Live acceptance update — 2026-11-30

The earlier pending-key entries above are historical. User-authorized synthetic NOTE generation passed through the compiled actual transport on the host. Real synthetic QUIZ generation passed on Android API26 and API37, including Android TLS, Keystore reopen, frozen selected-only text, strict validation, explicit Room save/receipt and independent grading. Keys were forgotten afterward; an exposed conversation key must be revoked by its owner. No live billing or all-task/physical-device claim follows.

A live response exposed ambiguous wide quiz fields: an answer index appeared as answer text while the correct-index list was empty. It was rejected without saving. Eight type-specific strict schema branches now remove irrelevant fields; SINGLE has correctIndex and TRUE_FALSE has truth. Alias conversion is narrow, legacy valid output stays readable, conflicting/wrong primitive values reject, and the captured synthetic malformed output remains rejected by a regression fixture. See VERIFICATION.md's Live Groq BYOK acceptance entry for exact hashes, 362 JVM tests, two native completion receipts, test-runner collection limitations and build/lint logs. The checked source is commit eb256f3; the live test requires explicit -PliveGroqSmoke=true and is absent from default tests/releases. Later source changes require their own regression and final artifact checks.


### Generated-content image ownership and current-owner recovery — 2026-11-30

373 JVM tests and twenty targeted native checks on each API26/API37 pass, zero failures/errors/skips; debug app/test assembly passes. AiJobStore now maintains a context-specific persistent image owner, unions request/instruction/output references (including escaped Unicode), pins before private-file publication and hydrates legacy work before any storage deletion. Unreadable AI work blocks cleanup rather than guessing. Frozen source capture pins inside the Room transaction. Explicit successful discard releases its owner; independent private contexts cannot release each other's pins. Tests exercise actual Trash purge/reopen, legacy hydration, corrupt-file fail-closed behavior and reference retention after editing output.

A failed initial19-test run exposed REVIEW becoming ready before its private write completed. Preview, result and saved states now complete their private write attempt before clearing working; a stale Stop action cannot cancel a finished result write. The new immediate stop/reopen regression covers all three states with one simulated provider request and no automatic retry. The original failed run remains under generated-content-targeted; it is not accepted evidence. No additional live provider calls or real keys were used.

Generated revision sheets now capture sources and publish their pinned private snapshot through the shared controller under one coherent Room lock. A saved small target ID and the private journal drive navigation only in the current resumed owner, replacing a callback into an old activity. Chapter/type filtering, repeated-target preservation, missing/empty source failure, case-study context, rotation while Room is blocked and deleted-parent rescue into another subject pass. Generation does not save canonical content until the user confirms Save. Raw overlong sheet titles are not silently truncated, and generation dialog choices survive recreation.

Passing logs: logs/phase-six/20261130-164954-221-generated-content-durable-api26.log and 20261130-165108-413-generated-content-durable-api37.log. Native XML: artifacts/verification/generated-content-durable/native. Build: 20261130-164605-899-generated-content-durable-ready.log. Checkpoint: artifacts/checkpoints/phase6-generated-content/Revispring-phase6-generated-content-debug.apk; source cfecc8c; versionCode13, Room6. Source includes the usability startup-thread lint correction; broader combined UI/storage regression and final minified acceptance remain required. Actual AI process-force-stop acceptance is still separate from cancelling/recreating a repository instance.

Generated-content final lint passes: 0 errors, 20 warnings (logs/phase-six/20261130-165324-248-generated-content-safety-final-lint.log). The version13 checkpoint SHA256 is 62cf49c51112c2d034e7466089eeca8524e23f09de3baba41e047a030f51ffcf. Broader combined regression/final release acceptance remains open.
