# Version1.2 hardening contract

Historical acceptance contract; see RELEASE_1_4.md for the current release.

Version1.2 hardens the existing study workspace and adds timer-completion notifications without adding a study module, backend or AI.

Acceptance gates:
- Timer-completion setting, notification/precise-alarm permission and quiet-hour handling, durable claims, native alarm delivery with WorkManager recovery, pause/resume/manual-finish suppression, background process recovery and tap-to-session navigation; v3 backups with v1/v2 import.
- Shared identifier/reference validation on quiz and learning writes, including empty note drafts; failed changes are atomic.
- Edited content cannot inherit ratings from stale quiz attempts or stale review screens; rename/reorder preserves learning progress; historical snapshots stay immutable.
- Quiz reviews enforce current preferences, active subjects and quota transactionally; retrying the same review action is idempotent.
- Portable timestamps and snapshots reject inputs that cannot safely render; UTF-8 BOM is accepted; invalid file previews cannot retain a prior import candidate.
- Concurrent UI operations keep a truthful busy state; cancellation is propagated; save/discard behavior survives activity recreation; large text/landscape controls remain usable.
- Add targeted regression tests at JVM/Room/ContentResolver/Compose boundaries. Run existing suites, lint, debug and minified release builds; exercise release physical input and package a new candidate without altering earlier artifacts.
- Record exact scope, results, remaining phone/publication gates, files and commands; local Git checkpoint and clean working tree.

Local candidate implementation and final automated/visual verification are complete. See PHASE_THREE_DELIVERY.md for evidence and remaining physical-phone/publication acceptance gates.
