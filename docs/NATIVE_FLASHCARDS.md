# Advanced flashcards

Basic, reverse-pair, native cloze and constrained Markdown-template groups use the offline rich reader. Variants retain their authoring source and rendered faces. Historical review events retain independent faces, audio cues and the typed-answer policy used at review time.

Cloze supports repeated ordinals and balanced nested/math braces. Editing a group preserves surviving variant IDs; removed variants lose current schedules while completed history remains. Reverse variants have independent schedules. Templates expand only `{{front}}`, `{{back}}` and `{{hint}}` once; scripts and recursive expansion are excluded.

## Typed answers

Unicode-normalized comparison supports explicitly authored alternatives and optional case sensitivity. It is guidance: users still select Again/Hard/Good/Easy. Typed policy participates in content-change checks and immutable review snapshots.

## Image occlusion

The editor accepts a raster diagram and up to 20 stable covered regions. Set bounds by long-press/drag or accessible percentage fields and enter an answer description per region. Save generates static masked PNG faces while retaining the original bytes. SVG is not an occlusion input; animated images use the first frame for covered faces. Geometry changes regenerate masks; answer-only edits reuse them.

Group version hashes guard stale edits without putting large generated collections into Android saved state. Raw form journals, undo/redo, explicit save receipts and missing-parent rescue protect editing and process interruption. Optional audio authoring can stay collapsed without removing existing excerpts.

## Portability

JSON6 and flashcard CSVv2 retain native authoring metadata; ordinary cards remain compatible with CSVv1. Native ZIP includes referenced original/masked images, audio and requested historical faces. JSON/CSV alone do not include media bytes.

Anki export flattens native variants into rendered Basic notes and warns about omitted native authoring/typed/audio policies. Use native ZIP for complete preservation. See [Anki compatibility](ANKI_COMPATIBILITY.md), [audio study](AUDIO_STUDY.md), [recovery](CONTENT_RECOVERY.md) and [verification](VERIFICATION.md).
