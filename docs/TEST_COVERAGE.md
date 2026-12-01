# Feature coverage map

This map identifies implementation boundaries and the corresponding checked-in test suites. Suite names describe coverage; current pass/failure results and exact artifact identity belong in [verification](VERIFICATION.md) and [the release report](RELEASE_1_4.md). A JVM test does not establish Android lifecycle behavior, and a simulated transport does not establish a live provider request.

Engine implementations and tests live under `engine/src/main/kotlin/com/studyapp/engine` and `engine/src/test/kotlin/com/studyapp/engine`. Android feature/adapters live under `app/src/main/kotlin/com/studyapp/android`; instrumented suites are under `app/src/androidTest/kotlin/com/studyapp/android`.

| Capability | Implementation boundary | Representative suites |
| --- | --- | --- |
| Subjects, chapters and persisted study content | Room repositories, feature navigation and stable domain IDs | `RepositoryTest`, `ContentRepositoryTest`, `DatabaseMigrationTest`, `StudyWorkspaceFlowTest` |
| Quiz grading, timers and immutable results | `QuizEngine`, `AdvancedAssessment`, `AnswerEdits`, `AssessmentHistory` | `EngineTest`, `AdvancedAssessmentTest`, `AnswerEditsTest`, `SnapshotTest`, `AdvancedAssessmentStorageTest`, `AdvancedQuizUiTest`, `QuizFlowTest` |
| Exam entities and bounded plans | `Examinations`, `StudyPlanning`, examination UI | `ExaminationPlannerTest`, `ExaminationUiTest`, `WorkspaceStorageTest` |
| Recall scopes, adaptive/fixed/weekday recurrence and workload | `RevisionPlanner`, `RecallPolicies`, `RecallContext`, `RecallNotifications`, Android reminder adapters | `RevisionPolicyTest`, `RecallPoliciesTest`, `RecallNotificationsTest`, `FeatureSettingsStorageTest`, `RecallSettingsUiTest`, `ReminderTest` |
| Advanced flashcards, masks and typed guidance | `NativeCards`, `ImageOcclusion`, native group repository and card UI | `NativeCardsTest`, `ImageOcclusionTest`, `NativeCardStorageTest`, `NativeCardUiTest`, `OcclusionStorageTest`, `OcclusionUiTest` |
| Rich notes, Q&A and revision sheets | Markdown/rich renderer, content repositories, note/Q&A/generated-sheet editors | `RichTextTest`, `RichDocumentTest`, `RichWebViewTest`, `RichMathFlowTest`, `GeneratedSheetStorageTest`, `GeneratedSheetUiTest`, `StudyWorkspaceFlowTest` |
| Recording, imported audio, playlists and background playback | Media3 service/resolver, recording service and private attachment store | `AudioQueueTest`, `AudioPlaybackTest`, `AudioRecordingRecoveryTest`, `ZAudioRecordingServiceTest`, `AudioUiTest`, `AudioBundleStorageTest` |
| Audio flashcards and historical excerpts | `AudioCards`, stored cue resolution and clipped Media3 playback | `AudioCardsTest`, `AudioCardPlaybackTest`, `AudioCardUiTest`, `CardDraftUiTest` |
| PDFs and printable study content | Immutable attachment originals, document repository/renderer, sidecars and print adapter | `DocumentsTest`, `DocumentRepositoryTest`, `DocumentRendererTest`, `DocumentUiTest`, `StudyPrintingTest`, `StudyPrintingUiTest` |
| Search, tags, shortcuts and relationships | `ContentIndex`, `Knowledge`, `CardTags`, knowledge repository/UI | `KnowledgeTest`, `CardTagsTest`, `KnowledgeRepositoryTest`, `KnowledgeUiTest` |
| Independent copies, Trash and restore | `ContentDuplication`, `RecoveryEngine`, `RecoverySnapshots` and atomic receipts | `ContentDuplicationTest`, `RecoveryEngineTest`, `RecoverySnapshotsTest`, `ContentDuplicationRepositoryTest`, `RecoveryRepositoryTest`, `KnowledgeUiTest` |
| Durable raw forms and undo/redo | `TextJournal`, editor codecs, private AtomicFile stores and transactional publication | `TextJournalTest`, `EditorDraftTest`, note/Q&A/question/card draft engine suites; corresponding native session/UI suites and `DraftStoreTest` |
| Optional AI and study profile | `AiAuthoring`, `AiQuizWire`, `AiStudyProfile`, private repository/store, fixed Groq transport and encrypted key | `AiAuthoringTest`, `AiQuizWireTest`, `AiRepositoryTest`, `AiPrivateStoreTest`, `AiMediaRetentionTest`, `AiUiTest`, `GroqTransportTest` |
| Analytics, goals, calendar and samples | `LearningAnalytics`, `LearningTrends`, `StudyGoals`, `SampleLibrary` | `LearningAnalyticsTest`, `LearningTrendsTest`, `StudyGoalsTest`, `SampleLibraryTest`, `AnalyticsUiTest`, `StudyLifeUiTest` |
| Appearance, reading and Android integration | StudyTheme, reading preferences, permission UI, timer alarms, shortcuts and RemoteViews widget | `ReadingPreferencesTest`, `StudyLifeUiTest`, `TimerAlertsTest`, `TimerNotificationTest`, `StudyWidgetTest`, `KeyboardTabletUiTest`, `TabletLayoutTest` |
| JSON/CSV, Markdown/media and Anki portability | Pure validation/template/format adapters; Android staged files, SQLite and native compression | Portability/Anki/Markdown/SafeZip engine suites; `ContentPortabilityTest`, `BundlePortabilityTest`, `AnkiFilesTest`, `AnkiExportTest`, `AnkiImportUiTest`, `AnkiNativeCompatibilityTest` |
| Manual/automatic backups, limits and maintenance | Verified media bundles, folder adapter, reachability cleanup and bounded storage scan | `StudyBundleTest`, `AttachmentBundleTest`, `LargeLibraryTest`, `AutomaticBackupsTest`, `StorageMaintenanceTest`, `StorageUsageTest`, `LargeLibraryStorageTest` |

## Artifact and device acceptance

Exact signed/minified probes cover actual file pickers, compressed Anki import/export with independent official Anki, Markdown/images, quiz/card/focus recovery, audio/PDF persistence and background timer delivery. Separate debug-only checks perform real process stops for private AI recovery without provider calls. The release report identifies which bytes and devices actually passed.

Physical audibility, microphone quality, headset routes, OEM timing, personal-content compatibility and TalkBack require [phone acceptance](PHONE_TEST_1_4.md). Optional provider availability/output quality and Play account/store behavior remain separate external boundaries.
