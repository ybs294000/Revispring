# Local learning metrics

Insights describe recorded practice, not a measured probability of knowledge retention or mastery. No external analytics service is involved.

- Objective quiz accuracy is fully correct objective answers divided by answered objective questions. Skipped questions and descriptive/self-assessed responses are excluded from that denominator.
- Self-rated recall counts Hard/Good/Easy ratings out of all recorded recall ratings; Again is not counted as recalled. This is a personal rating, separate from objective correctness.
- Written responses are reported separately. An appended assessment may update their pending state but never rewrites the original attempt.
- Focus time is the union of recorded focus intervals, split at local calendar boundaries. Overlapping sessions do not multiply time. Breaks and guessed time spent on screens are excluded.
- QUIZ review logs duplicate completed-attempt evidence, so they are excluded from additional recall counts. Standalone revision ratings remain included. Future-dated events are excluded.

## Seven-day comparison

Compare the last seven local calendar dates, including today, with the preceding seven dates. Today is explicitly partial. Calendar boundaries respect the selected time zone, including daylight-saving transitions; a day is not assumed to last exactly 24 hours. Reuse the same daily evidence as the calendar.

Each period retains its own sample counts. Accuracy changes use percentage points: 50% now versus 75% previously is -25 percentage points. Recall changes use only self-rating denominators. A missing denominator remains No evidence, and change is Not comparable unless both periods have observations. Do not substitute 0% for missing evidence. A report containing fewer than fourteen consecutive dates has no weekly comparison.

Different questions, subject mixes and sample sizes can change the figures. Show both counts and date ranges; do not claim a causal improvement in learning or award an objective grade from a self-rating. These derived summaries require no database/portable-format change and do not alter schedules, history or study content.

Native acceptance and exact checkpoint evidence are recorded in VERIFICATION.md; the full Phase Six release remains incomplete.
