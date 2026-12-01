# Version 1.2 hardening reference

Historical behavior summary. Current capabilities and package identity are described in [Revispring 1.4](RELEASE_1_4.md).

Version 1.2 added focus/break completion notifications and hardened the existing study workspace.

## Timer completion

Alerts have an independent setting, permission and quiet-hour checks, durable claims, native alarm delivery with WorkManager recovery, and navigation to the saved session. Pause/resume/manual finish do not create duplicate completion alerts. JSON format 3 retains timer state while accepting formats 1 and 2.

## Data and lifecycle safety

Shared identifier/reference validation keeps failed writes atomic. Edited content cannot inherit stale ratings; unchanged renamed/reordered content retains progress. Historical attempts remain immutable. Review actions enforce current content, preferences and quotas transactionally, with action-ID deduplication.

Imports accept UTF-8 BOM and reject invalid renderable timestamps/snapshots. Invalid previews cannot retain earlier candidates. Overlapping operations expose their busy state; editor/reflection discard choices survive recreation. Large text and landscape layouts retain usable controls.

## Historical evidence

[The 1.2 release report](PHASE_THREE_DELIVERY.md) records the original artifact, commands, tests and visual checks. These results do not substitute for current-version acceptance. Physical-phone and publication boundaries are described in [release gates](RELEASE_CHECKLIST.md).
