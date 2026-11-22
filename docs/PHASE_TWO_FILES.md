# Second-phase file inventory

`A` indicates a new file; `M` indicates an updated file. Generated build outputs, local paths, logs and installable binaries remain ignored. This inventory excludes this report itself and final verification/release documentation updates.

```text
M	AGENTS.md
M	CHANGELOG.md
M	README.md
M	app/build.gradle.kts
A	app/schemas/com.studyapp.android.data.StudyDatabase/2.json
A	app/src/androidTest/kotlin/com/studyapp/android/ContentPortabilityTest.kt
A	app/src/androidTest/kotlin/com/studyapp/android/ContentRepositoryTest.kt
A	app/src/androidTest/kotlin/com/studyapp/android/DatabaseMigrationTest.kt
M	app/src/androidTest/kotlin/com/studyapp/android/ReminderTest.kt
A	app/src/androidTest/kotlin/com/studyapp/android/StudyWorkspaceFlowTest.kt
A	app/src/debug/AndroidManifest.xml
M	app/src/debug/kotlin/com/studyapp/android/TestDependencies.kt
A	app/src/debug/res/xml/test_file_paths.xml
M	app/src/main/kotlin/com/studyapp/android/MainActivity.kt
M	app/src/main/kotlin/com/studyapp/android/core/AppModule.kt
M	app/src/main/kotlin/com/studyapp/android/core/Reminders.kt
A	app/src/main/kotlin/com/studyapp/android/core/ui/StudyComponents.kt
A	app/src/main/kotlin/com/studyapp/android/data/ContentDatabase.kt
A	app/src/main/kotlin/com/studyapp/android/data/ContentRepository.kt
A	app/src/main/kotlin/com/studyapp/android/data/ContentStorage.kt
M	app/src/main/kotlin/com/studyapp/android/data/StudyDatabase.kt
M	app/src/main/kotlin/com/studyapp/android/data/StudyRepository.kt
M	app/src/main/kotlin/com/studyapp/android/features/app/AppViewModel.kt
M	app/src/main/kotlin/com/studyapp/android/features/app/ui/StudyApp.kt
M	app/src/main/kotlin/com/studyapp/android/features/history/ui/HistoryScreen.kt
A	app/src/main/kotlin/com/studyapp/android/features/learning/ui/CollectionScreens.kt
M	app/src/main/kotlin/com/studyapp/android/features/library/ui/LibraryScreens.kt
A	app/src/main/kotlin/com/studyapp/android/features/notes/ui/NoteScreens.kt
A	app/src/main/kotlin/com/studyapp/android/features/planning/ui/PlanningScreen.kt
A	app/src/main/kotlin/com/studyapp/android/features/revision/ui/LearningStudyScreen.kt
M	app/src/main/kotlin/com/studyapp/android/features/revision/ui/RevisionScreen.kt
M	app/src/main/kotlin/com/studyapp/android/features/settings/ui/SettingsScreen.kt
A	app/src/main/kotlin/com/studyapp/android/features/study/ui/StudyScreens.kt
A	app/src/main/res/drawable/ic_today.xml
M	docs/ARCHITECTURE.md
A	docs/JSON_FORMAT_SPEC.md
A	docs/PHASE_TWO.md
M	docs/PRODUCT_SPEC.md
M	docs/ROADMAP.md
A	docs/STUDYDESK_REFERENCE.md
A	engine/src/main/kotlin/com/studyapp/engine/LearningCsv.kt
A	engine/src/main/kotlin/com/studyapp/engine/LearningModels.kt
A	engine/src/main/kotlin/com/studyapp/engine/MarkdownNotes.kt
M	engine/src/main/kotlin/com/studyapp/engine/Models.kt
M	engine/src/main/kotlin/com/studyapp/engine/Portability.kt
A	engine/src/main/kotlin/com/studyapp/engine/RecallGuidance.kt
M	engine/src/main/kotlin/com/studyapp/engine/ReminderPolicy.kt
M	engine/src/main/kotlin/com/studyapp/engine/RevisionPlanner.kt
A	engine/src/main/kotlin/com/studyapp/engine/StudyPlanning.kt
A	engine/src/main/kotlin/com/studyapp/engine/StudySessions.kt
M	engine/src/test/kotlin/com/studyapp/engine/EngineTest.kt
A	engine/src/test/kotlin/com/studyapp/engine/LearningEngineTest.kt
M	scripts/adb_smoke.py
```
