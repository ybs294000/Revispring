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
