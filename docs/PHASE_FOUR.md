# Phase four: unlocked beta and public Pro preparation

Approved 2026-11-23. Baseline is the Revispring 1.2 candidate; the retained name is Revispring after the user requested another naming comparison. The native Kotlin app and old StudyApp interchange identifiers remain distinct from the historical Flutter StudyDesk reference.

## Deliverable

An installable, fully unlocked private beta with useful Pro conveniences, plus a separately controlled public-purchase path. No purchase or paywall can activate accidentally in beta. Keep the existing APK available as a fallback until a new candidate is built and verified.

## Implementation scope

1. Reusable named exam presets: validated configurations, duplicate/stale-edit safeguards, persistence and full backup/restore; starting from a preset snapshots its configuration into the attempt. Existing per-quiz/custom settings remain free.
2. Bulk collection management: explicit selection, move to a chapter or delete with confirmation, stale-selection protection and atomic changes. Preserve historical attempts/reviews and unchanged schedules.
3. Automatic backups: optional persisted folder grant through Android's picker, off by default, background scheduling, manual run/status and retention. Verify a new backup before pruning older managed files. Never delete unrelated files or export folder grants/purchase receipts. Manual full backup and restore remain free.
4. Play purchase preparation: a one-time non-consumable Pro product, actual Play price display, verified purchased-state entitlement, acknowledgement, pending/cancelled/error/restore/revocation behavior and offline access. Beta bypass is separate from actual purchase state and never exported as an entitlement. No backend or paid AI service.
5. Continue testing existing study workflows; use JVM tests for policies/algorithms, Android tests for storage/provider/worker/UI boundaries and limited visual inspection. Package a new beta APK and record exact evidence and remaining gates.

## External gates

The owner creates and verifies the Play account and supplies final public app identity/product configuration. Production signing and live license testing must precede real sales. Closed testing requires genuine eligible participants and Google's account-specific requirements; emulator tests do not replace it. Account/login/payment and publication remain owner-controlled.

## Limits

The 2026-11-24 expansion in PHASE_FIVE.md additionally authorizes image handling and Anki compatibility. BYOK AI, a backend, ads, analytics and hosting subscriptions remain outside the approved implementation. If the Pro/purchase path is not ready, ship the public core free and add the paid upgrade later. This fallback does not count unfinished paid features as completed or tested.

## Progress

- Presets/editor/start snapshots, stale-safe atomic bulk moves/deletes and optional verified automatic backups are implemented. The local Android folder provider passed persisted-grant restart, read-back, retention and unrelated-file checks.
- Beta/free builds omit the Play SDK entirely. The separate paid adapter compiles with a valid ephemeral RSA public key; signed-state policy/crypto and encrypted-cache tests pass. No live sale, pending-payment completion or refund has been performed.
- The expanded source passed 180 JVM and 145 Android cases per API26/API37, no failures/errors/skips. Debug/minified release/AAB build and signing/alignment checks pass. Exact artifact acceptance and delivery are recorded in RELEASE_1_3.md; live Play gates above remain owner-controlled.
- Name comparison retained Revispring. Preliminary research does not establish trademark rights.
