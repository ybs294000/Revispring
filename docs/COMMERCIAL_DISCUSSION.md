# Release business discussion — 2026-11-23

The user approved the staged release plan on 2026-11-23: an unlocked private beta first, then free core plus a target INR149 one-time Pro upgrade for public launch if ready. If paid features or purchases remain unreliable, the public release stays free and Pro follows later. The current candidate still has no purchase product, paywall or AI integration.

## Name

Earlier shorter recommendation: Revuni. Preliminary web/indexed-Play searches did not identify a matching study app. Unrelated uses of the word exist, so this is not a claim of worldwide uniqueness, available trademark rights or completed store clearance. The installed candidate remains Revispring until the final decision is applied and retested.

Reviso is unsuitable: a closely related revision/MCQ app already uses it on Google Play: https://play.google.com/store/apps/details?id=com.reviso.revision .

## Recommended model

Free download with a proposed INR149 one-time Pro purchase. Free study remains useful; manual backup/restore and access to existing content stay available. Candidate paid conveniences are saved exam presets, bulk management and backup automation. Exact paid scope must be settled and implemented before claiming these features or selling an upgrade. Do not make basic grading correctness, data recovery or accessibility premium.

The alternative is an entirely free first release to test retention, followed by Pro later. Free downloads alone do not earn money. Twenty purchases at INR149 equal INR2980 gross; store fees, refunds, taxes, registration and development costs reduce any profit. This is arithmetic, not a demand forecast. No revenue or profitability is promised.

BYOK AI is a later optional Pro workflow: each user supplies their supported provider credentials and pays their own API usage. Do not bundle unlimited owner-funded cloud AI with a lifetime purchase. No AI/hosting subscription, ads, backend or paid marketing is introduced by this proposal.

## Approved next phase

Keep private beta fully unlocked. Implement useful Pro conveniences (reusable exam presets, bulk collection management and automatic backups to a user-chosen folder), plus tested purchase/restore/pending/cancellation handling for a future public build. Existing core quiz controls, correctness, accessibility, manual backup/restore and access to saved content remain free. Live purchases require the owner's Play account/product configuration and license testing; a beta build must never charge users. No backend, paid hosting, ads or owner-funded AI is introduced.

See PHASE_FOUR.md for the concrete engineering scope. The current app name and binary do not change merely because this plan is approved; after the subsequent naming comparison, retain the original Revispring branding.

## Current evidence rechecked

The working tree was clean at the start of this discussion, at implementation commit fd59b88. Existing JUnit XML verifies 62 engine tests and 69 tests per API26/API37 emulator, with no failures/errors/skips. This was report revalidation, not a new execution of the suites. The installable APK's current SHA256 matches its stored receipt:

`803a0869b78283ea8b8f87a8d49efcb1e34f39ed0e6efa0609ea5d6953b03c01`

APK: artifacts/Revispring-LATEST-test.apk. Previous release evidence: PHASE_THREE_DELIVERY.md. The account guide is PLAY_ACCOUNT_SETUP.md. No app implementation was changed during this discussion.

Fee reference: https://support.google.com/googleplay/android-developer/answer/112622 . Applicable programmes and regions affect the fee; do not treat a flat fee illustration as guaranteed proceeds.

## Final naming choice after further brainstorming

Retain Revispring, the original choice. It conveys revision and a fresh start, fits the wider study workspace, and matches the existing book/bookmark identity. Revuni is shorter but less descriptive; Reviary suggests a study journal but is less obvious to spell; Revislet sounds too similar to Quizlet. Preliminary checks found no obvious matching study product for Revispring, but store/trademark clearance is still pending.

Exclude Recalloom and Revora because related education/recall apps already use those names. Recavo is also an existing app name. References checked on 2026-11-23:
- https://apps.apple.com/gb/app/recalloom/id6819160225
- https://revora.support/
- https://play.google.com/store/apps/details?id=com.richappz.recavo
