# Working agreement

Build an offline native Android app in Kotlin/Compose, never Flutter. Keep quiz and scheduling logic in the JVM-only engine module. No backend, auth, advertising, analytics, AI integration or paid services. The user has authorized phase two: flashcards, notes, Q&A, revision sheets, session tracking, reflections and next-day planning. The third round authorizes release hardening and timer-completion notifications; keep all core logic in the JVM engine.

Prioritize question and answer space. Use accessible Material 3 controls, system font scaling, light/dark themes and clear empty/error states. Do not replace verification with screenshots: use JVM tests for algorithms, instrumented tests for storage and critical UI flows, and limited visual inspection.

Run engine tests after algorithm changes; run app tests, lint and debug assembly after integration changes. Record results honestly in docs/VERIFICATION.md. No destructive Room migration, credentials, signing keys, hardcoded machine paths or unrequested publication. Keep schema exports under version control. Import data must validate completely before transaction writes. Historical attempts must retain snapshots.

Display name: Revispring. Preserve the technical application ID and StudyApp interchange identifiers for candidate update/backup compatibility. Keep root screens free of a repeated app-name toolbar. Offer Sky/Forest palettes independently of system/light/dark appearance. Permissions are optional, explained in Settings and requested by explicit actions; never block offline study behind permission onboarding.
