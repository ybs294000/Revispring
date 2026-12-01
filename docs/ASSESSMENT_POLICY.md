# Advanced assessment contract

Version1.4 supports eight question types with independent versioned grading and preserved historical evidence. Core/native results and current artifact acceptance are recorded in VERIFICATION.md and RELEASE_1_4.md.

## Objective rules

Numerical, fill-blanks, matching and ordering questions supplement the original choice types. Use exact bounded BigDecimal values for numerical answers and absolute/relative tolerances; reject nonfinite values and extreme precision/exponents before arithmetic. Fill blanks use stable IDs, multiple accepted answers, NFC normalization, trimmed/collapsed whitespace and optional case sensitivity with Locale.ROOT. Matching uses stable left/right IDs; ordering stores a separate correct ID sequence, independent of displayed/shuffled order. Optional partial credit is the fraction of correctly completed slots/positions, rounded once to milli-points. Zero credit uses the wrong-answer marking; a fully empty response is skipped. Hints deduct the configured penalty only from answered, graded questions.

New Question/Answer fields must validate by question kind. Preserve old choice grading exactly. Start attempts containing new types with gradingVersion2; permit version1 only for the original three choice types. Finished attempts retain definitions, answers, grading policy and result/grade snapshots. Old published JSON inputs remain accepted; new schema fields belong to the format6.

Ordering items start in a shuffled order independently of the choice-option shuffle switch. Learners use the move controls and confirm the displayed order. The saved attempt retains that presentation and response; a later review does not reshuffle them.

## Descriptive answers and historical assessment

Descriptive answers are explicitly self-assessed, never presented as objective correctness. A written response without a score is pending; its result is provisional and cannot display Passed. Timers may finish an unassessed response without silently declaring it incorrect.

For immediate-feedback practice, reveal the model/rubric and allow an explicit self score before completion. For finished attempts, append a separate immutable assessment revision instead of rewriting the original attempt/result. Each revision records stable attempt/question IDs, a per-question sequence, timestamp, score and optional comment. Validate contiguous unique sequences and nondecreasing timestamps against a finished descriptive response. Derived review results apply the latest revision while keeping the original result accessible. Later AI suggestions cannot silently change an objective or self-assessed historical score.

Exclude pending/descriptive self scores from objective quiz-accuracy analytics. Expose their pending/self-assessed status separately. Retry and due-queue creation must not quietly treat an unassessed answer as an objective failure.

## Passage/case contexts and portability

Attach a bounded stable-ID passage/case context to relevant questions; equal shared IDs must have equal definitions within a quiz/attempt. Current edits cannot rewrite an already-snapshotted attempt. Authoring changes to one shared passage should create a new context for that question unless an explicit bulk operation is provided.

Keep old CSV input and add an explicitly versioned CSV representation for structured fields; never silently drop a new answer specification on export. Cover exact grading boundaries, invalid references, partial credit, negative/hint marking, timed pending completion, immutable assessment revisions, old-format regressions, recreation, import/export and final UI flows.


## Response persistence and authoring

Typed responses update local UI immediately and enter a single-owner pending buffer with stable attempt/question IDs, input timestamps and sequence numbers. A 300 ms idle save coalesces typing. Navigation, checking, submission, lifecycle pause and timer processing flush pending responses first. An older persistence acknowledgement cannot remove newer input. Past-deadline input is not admitted to the buffer, and a failed save prevents a deliberate quiz action from silently grading stale text. Failed saves remain visible with retry; a process killed before the brief save interval cannot be promised every final keystroke.

Question publication compares the expected definition inside a Room transaction and merges into the latest quiz, preserving unrelated question edits. Type changes warn before replacing an existing answer setup. Image picker results re-check current fields and can target passages, matching items and descriptive models. Context changes clone the embedded passage identity rather than silently rewriting other questions. Ordinary authoring fields and typed responses are exercised across activity recreation.

Self-assessment percentages accept one decimal place without truncation and retain integer per-mille scores. Objective analytics exclude descriptive self scores; written/pending/assessed counts remain visible separately, and written activity still contributes to the study calendar/streak.
