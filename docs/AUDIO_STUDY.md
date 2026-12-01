# Audio notes and playlists

Audio notes belong to a subject and optional chapter. Each stores a title, listening notes, named timestamp bookmarks and a resume position. Subject-local playlists contain ordered, distinct note identifiers; removing or reordering an entry does not modify its recording.

## Import and recording

Import copies an audio-only file into private storage after bounded streaming, native track/duration inspection and SHA-256 verification. MP3, M4A/MP4 audio, AAC, Ogg, WAV, FLAC and WebM audio depend on the device decoder. Limits are 128 MiB and 24 hours per file, and 10,000 distinct playlist entries. Unsupported files fail before content publication.

Recording requests microphone access through an explicit action and uses AAC/MPEG-4 with a foreground microphone service. Completed captures remain private drafts until verified import and atomic save. Recovery is idempotent across a stop between commit and draft cleanup. Invalid or unfinalized captures cannot always be recovered; they remain visible for explicit discard. Imported playback needs no microphone permission.

## Playback

Media3/ExoPlayer and MediaSessionService provide background play/pause, seek, 15-second jumps, previous/next, 0.5–3× speed and repeat off/one/all. The service handles audio focus, noisy-output changes and system media controls. A durable transport checkpoint supports explicit resume without starting playback at app launch. Position updates preserve concurrent authoring edits.

Stored IDs resolve validated private files; caller-supplied URIs and metadata cannot substitute network or arbitrary local content. Deleting an active source pauses the remaining queue; deleting a queued source preserves current playback. Empty queues clear the checkpoint. Restore does not autoplay.

## Audio flashcards

Cards can retain immutable front/back excerpts with millisecond bounds. Reverse variants swap their audio faces; historical reviews retain their own cues. Opening a card never autoplays. The excerpt pauses when leaving the card and does not overwrite the audio-note playlist checkpoint. Library playback resumes explicitly.

**A portable ZIP includes the entire original recording**, even when a card plays only an excerpt. Bounds are playback metadata, not redaction or a trimmed export. JSON/CSV preserve references without audio bytes. Anki export omits native audio cues with a warning; native ZIP is the loss-preserving route.

## Backup and verification

Full media backups retain originals, notes, bookmarks, playlists and progress. Content-sharing selections reset personal resume positions unless history is included. Failed automatic backups do not prune the last good copy.

See [verification](VERIFICATION.md) for actual native/service/process results and [phone acceptance](PHONE_TEST_1_4.md) for audibility, microphone quality, headset routes and OEM background behavior. Emulator playback is not evidence of physical audio quality.
