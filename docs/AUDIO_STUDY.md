# Audio study — Phase Six development

The 1.3 public beta is unchanged. These capabilities are on the private phase-six branch for the unreleased 1.4 workspace. See PHASE_SIX.md and VERIFICATION.md for the exact checks; implementation is not evidence of physical microphone acceptance.

## Data and controls

Audio notes belong to a subject and optional unit. They hold a title, listening notes, timestamped named bookmarks and saved position. Subject-local playlists contain ordered, distinct note identifiers. Reordering or removing a playlist entry does not change the original recording. Track identity, rather than an array offset alone, controls queue reconciliation.

Import copies a selected audio-only file into private app storage after bounded streaming, native track/duration inspection and SHA-256 verification. Supported containers are MP3, M4A/MP4 audio, AAC, Ogg, WAV, FLAC and WebM audio, subject to the device decoder. Files are limited to 128 MiB and 24 hours; playlists to 10,000 distinct recordings. Unsupported or unreadable files fail before content is committed. File names are display metadata and never filesystem paths. Repairing a damaged immutable object preserves valid original metadata shared by existing notes.

Playback uses AndroidX Media3 1.11.1 (Apache 2.0), ExoPlayer and MediaSessionService. Controls include play/pause, seek, 15-second jumps, previous/next, 0.5–3× speed and repeat off/one/all. The service handles audio focus, noisy-output changes and foreground media notification controls. Completed tracks restart from zero; manual transitions retain the interrupted position. A separate atomic transport checkpoint supports explicit resume without starting playback when the app launches. Position updates merge into current records without overwriting concurrent authoring edits.

Same-UID controllers can select stored IDs; system-trusted controllers receive transport access. Supplied URIs and metadata are ignored: the service derives private paths and labels from current validated records and verified bytes. Untrusted connections and arbitrary network/file substitution are rejected.

## Recording and recovery

Record audio first explains microphone access, then requests Android permission through an explicit action. Imported playback needs no microphone grant. Capture uses AAC/MPEG-4 in a foreground microphone service with a Stop & save notification. Focus loss and task dismissal end capture and attempt a save. Limits stop capture before excessive file size or duration. A very short or interrupted capture may not contain a finalized audio container.

A private draft descriptor and recording file survive until publication and the Room commit succeed. Recovery is idempotent if the process stopped between commit and draft cleanup. Finished drafts can be recovered into the selected subject/unit. Invalid drafts remain visible until explicit discard; an active capture or recovery cannot be discarded concurrently. The app never claims damaged, unfinalized audio can always be recovered.

## Portability and remaining integration

JSON contains descriptors and references; a portable ZIP includes original audio bytes, notes, bookmarks and playlist order. Full backups preserve progress. Content-sharing selections reset personal resume positions unless history is included and bring required parents/assets. Automatic backups use the same verified binary-bundle adapter and do not prune previous backups after a failed new export.

Audio flashcard authoring/playback, shared content trash/recovery, richer storage management and final minified-APK acceptance remain part of the accepted Phase Six scope. They are not covered merely by the audio-note adapters. Physical microphone quality, Bluetooth hardware and OEM background restrictions need real-device acceptance.

Primary references: [Media3 releases](https://developer.android.com/jetpack/androidx/releases/media3), [background playback](https://developer.android.com/media/media3/session/background-playback), [MediaRecorder](https://developer.android.com/media/platform/mediarecorder). The release POM declares Apache License 2.0; no media service or account is required.

## Audio flashcards — in-progress checkpoint

Cards can retain immutable front/back excerpts (original content-addressed asset, label, start/end in milliseconds) in the current private branch. Reverse variants swap their audio faces. Typed/history snapshots also retain these excerpts; selected deck bundles include assets needed by included historical reviews, even after an audio note or current card cue is removed. This is implementation in progress until the native checks below are accepted.

Playback resolves an internal cue identity from stored current/historical content, verifies the original file and applies the stored Media3 clipping bounds. Caller URI/metadata/bounds are ignored. Card excerpts do not overwrite the saved audio-note playlist queue; an explicit action resumes that queue. No clip autoplays when opening a card. The card player pauses its excerpt on disposal. Original audio-note background playback remains available independently.

Portable ZIP sharing includes the **entire original recording**, even if a card plays only a short excerpt. Clip bounds are playback metadata, not redaction or a trimmed export. JSON/CSV v2 preserve cue metadata without the recording bytes. Anki export warns that audio-card excerpts are omitted; native ZIP is the loss-preserving route for these cards. This does not add support for arbitrary Anki audio imports.

Platform references: https://developer.android.com/reference/androidx/media3/common/MediaItem.ClippingConfiguration and https://developer.android.com/reference/androidx/media3/session/MediaSession.ConnectionResult.AcceptedResultBuilder . Actual microphone/OEM/physical-device acceptance remains external; synthetic WAV checks are not microphone tests.

### Audio flashcards checkpoint — 2026-11-27

232 JVM tests and 16 Android tests per API26/API37 pass, zero failures/errors/skips. Debug/test APK build and lint pass (0 errors, 9 warnings). Actual Media3 playback applies a stored 2–4 second excerpt, ends at its clip boundary and explicitly resumes a separately saved six-second library position. Late transport writes cannot overwrite that held queue. Controller URI/clip substitutions are ignored; historical clips still resolve after source edits. Selected deck/history ZIP restore verifies original WAV bytes and cue definitions without needing a surviving audio note. Original background playback/seek/speed/repeat/reconnect/completion, playlist/bookmark/microphone-denial UI and native cloze/template/typed storage/UI checks also pass.

Authoring tests reject out-of-duration bounds, retain edits through recreation, never autoplay a newly opened card and pause its excerpt after rating. One API37 Sky/dark audio-card screenshot was visually inspected: prompt, labelled replay/pause and duration fit without visible clipping. The painted frame is before reveal; the revealed answer and saved review are asserted separately by native tests. Evidence: artifacts/verification/phase6-audio-cards; logs/phase-six/20261127-112245-546-audio-cards-native.log. Synthetic WAV playback is not a physical microphone/audibility/OEM check. Native audio exports explicitly disclose that ZIP includes the entire source recording and Anki omits audio cues. The preserved 1.3 APK SHA remains 7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9. Image occlusion and other remaining Phase Six acceptance are still required; no final/public 1.4 artifact is claimed.


### Audio deletion integration — 2026-11-28

The background Media3 service now reconciles deleted library sources and cues from Room invalidation, rechecks current storage before acting on delayed snapshots, and avoids applying a stale reconciliation after a newer queue change. Deleting the active source pauses the remaining queue; deleting a queued source preserves current playback. Empty queues clear the durable transport checkpoint. Restoration does not initiate playback. Historical saved audio excerpts remain resolvable through their retained evidence.

299 JVM tests remain passing; debug/test APK assembly and lint pass (0 errors, 10 warnings). 18 focused Android tests pass on each API26/API37 emulator, zero failures/errors/skips. The suite includes real local ExoPlayer background playback, current/queued deletion, subject deletion, checkpoint reconciliation, restoration without autoplay, historical clipped audio, and repeated recovery/storage regressions. It supplements the earlier 26-per-device recovery/UI checkpoint; these overlapping suites are not a full-device regression or physical audibility test. Build: 20261128-130422-029-recovery-audio-build.log. Native: 20261128-130713-851-phase6-recovery-audio-api26.log and 20261128-130924-817-phase6-recovery-audio-api37.log. Retained reports: artifacts/verification/phase6-recovery-audio.

Further recovery interruption/media/provenance acceptance, legacy callback hardening, authoring undo/private draft journals, BYOK, remaining accepted product work and exact final minified release acceptance remain required. Public 1.3 remains unchanged.
