# Advanced assessment contract — Phase Six implementation plan

This document specifies the next stage; the new types are not yet implemented in app sources. The published 1.3 choice engine and its version-one historical results remain the verified baseline.

## Objective rules

Add numerical, fill blanks, matching and ordering questions. Use exact bounded BigDecimal values for numerical answers and absolute/relative tolerances; reject nonfinite values and extreme precision/exponents before arithmetic. Fill blanks use stable IDs, multiple accepted answers, NFC normalization, trimmed/collapsed whitespace and optional case sensitivity with Locale.ROOT. Matching uses stable left/right IDs; ordering stores a separate correct ID sequence, independent of displayed/shuffled order. Optional partial credit is the fraction of correctly completed slots/positions, rounded once to milli-points. Zero credit uses the wrong-answer marking; a fully empty response is skipped. Hints deduct the configured penalty only from answered, graded questions.

New Question/Answer fields must validate by question kind. Preserve old choice grading exactly. Start attempts containing new types with gradingVersion2; permit version1 only for the original three choice types. Finished attempts retain definitions, answers, grading policy and result/grade snapshots. Old published JSON inputs remain accepted; new schema fields belong to the still-unreleased format6.

## Descriptive answers and historical assessment

Descriptive answers are explicitly self-assessed, never presented as objective correctness. A written response without a score is pending; its result is provisional and cannot display Passed. Timers may finish an unassessed response without silently declaring it incorrect.

For immediate-feedback practice, reveal the model/rubric and allow an explicit self score before completion. For finished attempts, append a separate immutable assessment revision instead of rewriting the original attempt/result. Each revision records stable attempt/question IDs, a per-question sequence, timestamp, score and optional comment. Validate contiguous unique sequences and nondecreasing timestamps against a finished descriptive response. Derived review results apply the latest revision while keeping the original result accessible. Later AI suggestions cannot silently change an objective or self-assessed historical score.

Exclude pending/descriptive self scores from objective quiz-accuracy analytics. Expose their pending/self-assessed status separately. Retry and due-queue creation must not quietly treat an unassessed answer as an objective failure.

## Passage/case contexts and portability

Attach a bounded stable-ID passage/case context to relevant questions; equal shared IDs must have equal definitions within a quiz/attempt. Current edits cannot rewrite an already-snapshotted attempt. Authoring changes to one shared passage should create a new context for that question unless an explicit bulk operation is provided.

Keep old CSV input and add an explicitly versioned CSV representation for structured fields; never silently drop a new answer specification on export. Cover exact grading boundaries, invalid references, partial credit, negative/hint marking, timed pending completion, immutable assessment revisions, old-format regressions, recreation, import/export and final UI flows.
