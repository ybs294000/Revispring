# Optional user-key AI

Optional AI uses a personal Groq account/API key and is disabled by default. Ordinary study remains offline. Each request requires explicit enablement, a selected-context preview and Send. Provider eligibility, terms, availability and account limits apply independently of the app.

The configured model is `openai/gpt-oss-20b` through Groq. This is not an OpenAI API or ChatGPT account integration. API access is restricted to eligible adults; the restriction applies only to optional online AI.

## Boundaries

Keys/settings use Android Keystore AES-GCM authenticated encryption and AtomicFile storage in noBackupFilesDir. Keys never enter Room, DataStore study preferences, exports, backup bundles, saved-state Bundles, logs or outgoing prompt text. The Authorization header goes only to the fixed Groq HTTPS endpoint. Redirects, arbitrary endpoints, automatic retries, tool calls, web grounding and file uploads are excluded.

Requests contain the instruction and explicitly selected individual note/question/card/Q&A text only. Preview freezes exactly what is sent; selecting an existing note for revision includes its text in that preview. There is no automatic library traversal, backlink expansion, OCR, transcription or binary attachment upload. Plaintext private AI work stays on-device outside backups; it must be saved to the library to enter a normal backup.

Generation supports quizzes (all eight engine question types), flashcards, Q&A, notes, revision sheets, explanations, advisory answer feedback and existing-note revision. Model output is untrusted: byte/depth/version/schema/content limits and canonical engine validation apply before a preview can be saved. Stable IDs are assigned locally. Advisory evaluation never edits attempts, scores or assessments. Existing-note revision checks a frozen source hash; a changed/removed source can be rescued as a new note.

Canonical generated content and its bounded request-bound receipt commit in one Room transaction. Replays must not create duplicates or overwrite later edits. Interrupted network work is never resent automatically. Adding Internet permission requires updating privacy/permission text and the release packaging verifier; rich-content WebViews must retain explicit network blocking.

## Local study profile

A provider key authenticates the account; it does not import ChatGPT memories, conversations or subscription benefits. Optional level/course/exam/language/explanation-style/goals/instructions are stored in normal local preferences. Full backups containing preferences include this profile, but never the separately encrypted key. Each request defaults to excluding the profile. The user's Include my study profile switch copies its current text into the frozen send preview; editing the saved profile later does not alter an already reviewed request. Neither progress history nor inferred preferences are silently appended.

## Verification

Synthetic transport, schema, persistence, cancellation, error, consent/profile and image-retention tests cover app behavior without provider requests. Separate real synthetic checks passed host note generation and Android quiz generation on API26/API37 through the actual transport, TLS, Keystore, validated preview, explicit save and Room acknowledgement. Real calls do not establish future provider availability or output quality. No credential or personal study content is retained in test evidence.

Final process-recovery and artifact acceptance are recorded in [release verification](RELEASE_1_4.md). Private interrupted requests never resend automatically. AI advice is not objective grading and generated content requires review.

## Provider references

[API reference](https://console.groq.com/docs/api-reference), [structured outputs](https://console.groq.com/docs/structured-outputs), [rate limits](https://console.groq.com/docs/rate-limits), [data handling](https://console.groq.com/docs/your-data) and [service agreement](https://console.groq.com/docs/legal/services-agreement).
