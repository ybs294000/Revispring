# StudyDesk reference assessment

Reviewed local read-only checkout of ybs294000/StudyDesk at commit `262af8b` (README, PROJECT_STATUS, JSON_FORMAT_SPEC and tests). This repository is a prior Flutter application, with Riverpod/GoRouter and platform-specific persistence. Its feature descriptions are reference material rather than evidence that every behavior is release-ready; its own status document identifies limited automated coverage.

Useful workflow ideas applied here: optional chapter grouping, due work across content types, carry-forward reflections, explicit local generation of revision material, and portable content with validation. Native StudyApp retains Kotlin/Compose, Room, Hilt and a JVM-only engine with deterministic tests.

StudyDesk deck/quiz wrappers use `studydesk_version`, `type` and `content`. StudyApp uses `format: studyapp`, numeric version 1/2 and typed collections. There is no direct compatibility or silent conversion. Its FSRS metadata, keyword-weight grading, LaTeX/wiki links, voice recall, AI providers, web/desktop targets and gamification are not adopted by this phase. Supporting legacy data requires an explicit migration feature with fixtures.

No Flutter source or assets were copied into the native application. Existing licensing and provenance must be reviewed before any future reuse.
