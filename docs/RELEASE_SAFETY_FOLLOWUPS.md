# Remaining release safety checks

These are implementation/acceptance follow-ups, not completed features. They supplement the full PHASE_SIX inventory.

- Drafts: notes/sheets now pass source-version, transactional acknowledgement, current-owner recreation, undo/redo media, actual process recovery and private-byte-quota/canonical-save checks. Q&A and question forms now pass the same contracts (see VERIFICATION.md). Extend them to card raw forms; test their maximum accepted forms and errors independently.
- Text bounds: current authoring fields use String.take limits. During journal integration, avoid splitting UTF-16 surrogate pairs or silently dropping the tail of a pasted document. Use explicit input/validation feedback and retain accepted content. Test emoji/Hindi and the maximum note boundary.
- Recovery budgets: RecoveryEngine.delete checks the whole portable JSON budget. Complete the active-content recovery/deletion UX when a large library or its new snapshot exceeds that budget, including a deliberately confirmed permanent-removal/export path if needed. Test a near-limit and already-oversized library, keep history intact and never silently substitute permanent deletion.
- Update compatibility: public 1.3 and private checkpoints are preserved. Before exposing new persisted workspace save-receipt fields, raise development version codes appropriately and verify supported forward upgrades. Strict older serializers can reject newer workspace fields; never recover by clearing data or a destructive migration. Do not recommend a checkpoint downgrade as a data-safe recovery strategy.
- Exact final release: repeat full regression/migration/backup/permission/interruption checks and modern compressed Anki import/export on the actual minified signed APK. Preserve protected public artifacts. Physical phone, TalkBack/OEM, real microphone audibility and Play/billing gates must be reported honestly.

- Note authoring follow-ups for general editor rollout: keep copy-dialog naming/search controls bounded and recoverable across recreation; finish current-owner navigation after generated-sheet preparation; exercise deleted-parent copy rescue explicitly. Avoid using rich-renderer formula/count limits as the only private-journal media scanner: malformed or renderer-oversized authored text still needs conservative media retention and a repair path. These do not replace the remaining question/card/Q&A raw-form integration.

- Resolved for notes: an explicit raw-tag edited marker preserves exact imported comma-containing tags during unrelated edits. Legacy/current-form JVM checks and a native canonical body-edit regression cover this; maintain the contract during general editor refactoring.

- Optional AI follow-ups before final release: perform the pending real user-key Groq request with synthetic text; extend exact-APK process checks to interrupted AI work/key reopening (current actual force-stops cover note/Q&A/question only). Verify media reachability for frozen selected source text/unsaved AI results if the source is deleted and cleanup runs; private AI work must not silently lose referenced local images. No binary upload is implied.


## 2026-11-30 integration update

The card journal, all44 formerly clipped callbacks, coherent generated-sheet navigation/deleted-parent rescue, frozen AI image leases, live synthetic Groq acceptance, editable/indexed imported Anki tags and explicit export/permanent-removal fallback are now implemented. Their targeted/engine evidence is in VERIFICATION.md; final full regression, actual AI process recovery and exact signed/minified artifact acceptance are still required before closing the release. Keep earlier failures/checkpoints distinct from final acceptance. PHONE_TEST_1_4.md and ACCEPTANCE_1_4.md cover the owner handoff and full planned inventory.
