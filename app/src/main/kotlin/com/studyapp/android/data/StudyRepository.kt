package com.studyapp.android.data

import androidx.room.withTransaction
import com.studyapp.engine.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton

 data class Library(
    val subjects: List<Subject> = emptyList(), val chapters: List<Chapter> = emptyList(),
    val quizzes: List<Quiz> = emptyList(), val attempts: List<Attempt> = emptyList(),
    val reviews: List<ReviewState> = emptyList(), val logs: List<ReviewLog> = emptyList(), val study: StudyLibrary = StudyLibrary(),
    val workspace: StudyWorkspace = StudyWorkspace(),
) {
    val recallContext: RecallContext by lazy(LazyThreadSafetyMode.PUBLICATION) {
        RecallContext(study.recallPolicies, (study.decks.map { it.id to it.chapterId } + study.notes.map { it.id to it.chapterId } + study.qaBanks.map { it.id to it.chapterId }).toMap())
    }
}
/** Immutable UI snapshot converted without another database query. */
fun Library.asPack(preferences: Preferences? = null) = StudyPack(subjects=subjects,chapters=chapters,quizzes=quizzes,attempts=attempts,reviews=reviews,reviewLogs=logs,preferences=preferences,
    decks=study.decks,notes=study.notes,qaBanks=study.qaBanks,learningStates=study.learningStates,learningEvents=study.learningEvents,sessions=study.sessions,plans=study.plans,
    ankiArchives=study.ankiArchives,recallPolicies=study.recallPolicies,examPresets=study.examPresets,workspace=workspace)

@Singleton class StudyRepository @Inject constructor(private val db: StudyDatabase) {
    private val dao get() = db.dao()
    private val json get() = Portability.json
    // Materialize one coherent Room transaction before emitting. A delayed Flow collector
    // must never decode an old row after maintenance reclaims its obsolete chunks.
    val library = db.invalidationTracker.createFlow("subjects", "chapters", "quizzes", "attempts", "reviews", "review_logs", "decks", "notes", "qa_banks", "learning_states", "learning_events", "study_sessions", "daily_plans", "anki_archives", "recall_policies", "exam_presets", "workspace_state").map {
        db.withTransaction {
            val pack = snapshotInternal()
            Library(pack.subjects.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }, pack.chapters.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }, pack.quizzes, pack.attempts.sortedByDescending { it.startedAt }, pack.reviews, pack.reviewLogs,
                StudyLibrary(pack.decks, pack.notes, pack.qaBanks, pack.learningStates, pack.learningEvents, pack.sessions.sortedByDescending { it.startedAt }, pack.plans, pack.ankiArchives, pack.recallPolicies, pack.examPresets),pack.workspace)
        }
    }.flowOn(Dispatchers.Default)
    suspend fun save(subject: Subject) { require(validId(subject.id) && subject.name.isNotBlank() && subject.name.length <= 300); dao.put(SubjectRow(subject.id, subject.name.trim(), subject.archived)) }
    suspend fun save(chapter: Chapter) { require(validId(chapter.id) && chapter.name.isNotBlank() && chapter.name.length <= 300); dao.put(ChapterRow(chapter.id, chapter.subjectId, chapter.name.trim())) }
    suspend fun save(quiz: Quiz, now: Long = System.currentTimeMillis()) = db.withTransaction {
        quiz.validate(); require(validTime(now))
        val pack = snapshotInternal()
        val before = pack.quizzes.find { it.id == quiz.id }
        val newQuestions = quiz.questions.associateBy { it.id }
        val reviews = pack.reviews.mapNotNull { review ->
            if (review.quizId != quiz.id) review else {
                val question = newQuestions[review.questionId]
                val old = before?.questions?.find { it.id == review.questionId }
                when {
                    question == null -> null
                    old != null && ReviewContent.same(old, question) -> review
                    else -> ReviewState(question.id, quiz.id, now)
                }
            }
        }
        val updated = pack.copy(quizzes = pack.quizzes.filter { it.id != quiz.id } + quiz, reviews = reviews)
        Portability.validate(updated.copy(recallPolicies = RecallPolicies.reachable(updated)))
        FeatureSettingsStorage.prune(db, updated)
        dao.put(QuizRow(quiz.id, quiz.subjectId, PayloadStorage.encode(db, quiz)))
        pack.reviews.filter { it.quizId == quiz.id }.forEach { dao.deleteReview(it.questionId) }
        reviews.filter { it.quizId == quiz.id }.forEach { dao.put(ReviewRow(it.questionId, PayloadStorage.encode(db, it))) }
    }
    /** Metadata dialogs cannot republish stale question lists over a concurrent authoring save. */
    suspend fun saveQuizMetadata(next:Quiz,expected:Quiz?)=db.withTransaction {
        val current=dao.quiz(next.id)?.let {PayloadStorage.decode<Quiz>(db,it.payload)}
        fun metadata(value:Quiz)=value.copy(questions=emptyList())
        if(expected==null){require(current==null){"This quiz already exists. Reopen it before editing."};save(next)}
        else {
            require(next.id==expected.id && next.subjectId==expected.subjectId)
            require(current!=null && metadata(current)==metadata(expected)){"Quiz settings changed. Reopen the dialog before saving."}
            save(current.copy(title=next.title,description=next.description,config=next.config,chapterId=next.chapterId))
        }
    }
    suspend fun saveQuestion(quizId: String,next: Question,expected: Question?) = db.withTransaction {
        val quiz=dao.quiz(quizId)?.let {PayloadStorage.decode<Quiz>(db,it.payload)} ?: error("Quiz no longer exists")
        require(quiz.questions.find {it.id==next.id}==expected) {"This question changed. Reopen it before saving."}
        val questions=if(expected==null)quiz.questions+next else quiz.questions.map {if(it.id==next.id)next else it}
        save(quiz.copy(questions=questions))
    }
    suspend fun deleteSubject(id: String) = db.withTransaction { RecoveryStorage.deleteCurrent(db,this@StudyRepository,ContentRef(ContentKind.SUBJECT,id)) }
    suspend fun deleteChapter(id: String) = db.withTransaction { RecoveryStorage.deleteCurrent(db,this@StudyRepository,ContentRef(ContentKind.UNIT,id)) }
    suspend fun deleteQuiz(id: String) = db.withTransaction { RecoveryStorage.deleteCurrent(db,this@StudyRepository,ContentRef(ContentKind.QUIZ,id)) }
    suspend fun start(quiz: Quiz, config: QuizConfig, now: Long): Attempt = db.withTransaction {
        val current = dao.quiz(quiz.id)?.let { PayloadStorage.decode<Quiz>(db, it.payload) } ?: error("Quiz no longer exists")
        val a = QuizEngine.start(current, config, now)
        dao.put(AttemptRow(a.id, PayloadStorage.encode(db, a))); a
    }
    suspend fun retry(id: String, now: Long): Attempt = db.withTransaction {
        val old = loadAttempt(id)
        require(old.finishedAt != null) { "Finish the attempt first" }
        val q = QuizEngine.retryQuiz(old,assessments=WorkspaceStorage.read(db).assessments)
        q.validate(false)
        val a = QuizEngine.start(q, now = now).copy(quizId = old.quizId)
        dao.put(AttemptRow(a.id, PayloadStorage.encode(db, a))); a
    }
    private suspend fun loadAttempt(id: String) = dao.attempt(id)?.let { PayloadStorage.decode<Attempt>(db, it.payload) } ?: error("Attempt not found")
    suspend fun changeAttempt(id: String, revision: Boolean, now: Long, action: (Attempt) -> Attempt): Attempt = db.withTransaction {
        val old = loadAttempt(id)
        val next = action(QuizEngine.tick(old, now))
        require(next.id == old.id)
        require(old.finishedAt == null || next == old) { "Completed attempts are immutable" }
        if (next != old) {
            Portability.validateAttempt(next)
            dao.put(AttemptRow(next.id, PayloadStorage.encode(db, next)))
            val finished = next.finishedAt
            if (old.finishedAt == null && finished != null && revision) {
                val source = dao.quiz(next.quizId)?.let { PayloadStorage.decode<Quiz>(db, it.payload) }
                next.questions.filter { q -> source?.questions?.any { ReviewContent.same(it, q) } == true }.forEach { q ->
                    val state = dao.review(q.id)?.let { PayloadStorage.decode<ReviewState>(db, it.payload) }
                    if ((state?.lastReviewedAt ?: 0) > finished) return@forEach
                    val grade=Grading.question(q,next.answers[q.id] ?: Answer(),next.config)
                    if(grade.pending)return@forEach
                    val correct=grade.correct
                    val reviewed = RevisionScheduler.fromQuiz(state, next.quizId, q, correct, finished)
                    dao.put(ReviewRow(q.id, PayloadStorage.encode(db, reviewed)))
                    val log = ReviewLog(questionId = q.id, at = finished, rating = if (correct) Rating.GOOD else Rating.AGAIN, nextDueAt = reviewed.dueAt, source = "QUIZ")
                    dao.put(ReviewLogRow(log.id, PayloadStorage.encode(db, log)))
                }
            }
        }
        next
    }
    suspend fun rate(questionId: String, rating: Rating, now: Long, dailyLimit: Int = 500, zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        preferences: Preferences? = null, expected: ReviewState? = null, expectedQuestion: Question? = null, actionId: String? = null) = db.withTransaction {
        require(validTime(now) && (actionId == null || validId(actionId)))
        val logs = dao.allLogs().map { PayloadStorage.decode<ReviewLog>(db, it.payload) }
        logs.find { it.id == actionId }?.let { require(it.questionId == questionId && it.source == "REVISION"); return@withTransaction }
        val old = dao.review(questionId)?.let { PayloadStorage.decode<ReviewState>(db, it.payload) } ?: error("Review no longer exists")
        val quiz = dao.quiz(old.quizId)?.let { PayloadStorage.decode<Quiz>(db, it.payload) } ?: error("Quiz no longer exists")
        val question = quiz.questions.find { it.id == questionId } ?: error("Question no longer exists")
        require(dao.allSubjects().any { it.id == quiz.subjectId && !it.archived }) { "This subject is archived" }
        preferences?.let { it.validate(); require(it.revisionEnabled && it.quizRevision) { "Quiz revision is paused" } }
        require(expected == null || old == expected) { "This review changed. Reveal the current question again." }
        require(expectedQuestion == null || ReviewContent.same(question, expectedQuestion)) { "This question changed. Reveal the current question again." }
        val context = RecallContext.from(snapshotInternal())
        val target = context.target(quiz, questionId)
        val currentPreferences = preferences ?: Preferences()
        require(context.resolve(target, currentPreferences).included) { "Revision is paused or excluded for this quiz" }
        require(context.due(target, old.dueAt, old.lastReviewedAt, currentPreferences, zone, old.intervalDays == 0 && old.lastReviewedAt != null) <= now) { "This question is not due yet" }
        val limit = preferences?.dailyReviewLimit ?: dailyLimit
        require(limit in 1..500)
        require(RevisionPlanner.reviewedToday(logs, now, zone) + LearningPlanner.reviewedToday(db.contentDao().allLearningEvent().map { PayloadStorage.decode<LearningEvent>(db, it.payload) }, now, zone) < limit) { "Daily revision limit reached" }
        val next = RevisionScheduler.review(old, rating, now)
        dao.put(ReviewRow(questionId, PayloadStorage.encode(db, next)))
        val log = ReviewLog(id = actionId ?: newId(), questionId = questionId, at = now, rating = rating, nextDueAt = context.due(target, next.dueAt, next.lastReviewedAt, currentPreferences, zone, rating == Rating.AGAIN))
        dao.put(ReviewLogRow(log.id, PayloadStorage.encode(db, log)))
    }
    suspend fun scheduleQuiz(id: String, now: Long) = db.withTransaction {
        val q = dao.quiz(id)?.let { PayloadStorage.decode<Quiz>(db, it.payload) } ?: error("Quiz no longer exists")
        q.questions.forEach { question -> if (dao.review(question.id) == null) dao.put(ReviewRow(question.id, PayloadStorage.encode(db, ReviewState(question.id, id, now)))) }
    }
    suspend fun snapshot(preferences: Preferences? = null): StudyPack = db.withTransaction { snapshotInternal(preferences) }
    private suspend fun snapshotInternal(preferences: Preferences? = null): StudyPack {
        val extra = ContentStorage.snapshot(db)
        return StudyPack(
        subjects = dao.allSubjects().map { Subject(it.id, it.name, it.archived) },
        chapters = dao.allChapters().map { Chapter(it.id, it.subjectId, it.name) },
        quizzes = dao.allQuizzes().map { PayloadStorage.decode<Quiz>(db, it.payload) },
        attempts = dao.allAttempts().map { PayloadStorage.decode<Attempt>(db, it.payload) },
        reviews = dao.allReviews().map { PayloadStorage.decode<ReviewState>(db, it.payload) },
        reviewLogs = dao.allLogs().map { PayloadStorage.decode<ReviewLog>(db, it.payload) }, preferences = preferences,
        decks = extra.decks, notes = extra.notes, qaBanks = extra.qaBanks, learningStates = extra.learningStates, learningEvents = extra.learningEvents, sessions = extra.sessions, plans = extra.plans,
        ankiArchives = extra.ankiArchives, recallPolicies = extra.recallPolicies, examPresets = extra.examPresets, workspace=WorkspaceStorage.read(db),
    )
    }
    suspend fun checkImport(pack: StudyPack) = db.withTransaction {
        validatedImport(pack, snapshotInternal())
        Unit
    }
    private fun validatedImport(pack: StudyPack, snapshot: StudyPack): StudyPack {
        Portability.validate(pack)
        // Imported finished timers are historical; never replay their pending alerts.
        val incoming = pack.copy(sessions = pack.sessions.map { if (it.timerCompletedAt != null) it.copy(completionHandled = true) else it })
        val importedSessionIds = incoming.sessions.map { it.id }.toSet()
        val old = snapshot.copy(sessions = snapshot.sessions.map { if (it.id in importedSessionIds && it.timerCompletedAt != null) it.copy(completionHandled = true) else it })
        fun <T> merged(a: List<T>, b: List<T>, key: (T) -> String): List<T> {
            val map = a.associateBy(key).toMutableMap()
            b.forEach { item -> require(map[key(item)] == null || map[key(item)] == item) { "Identifier conflict: ${key(item)}. Existing data was not changed." }; map[key(item)] = item }
            return map.values.toList()
        }
        val combined = StudyPack(subjects = merged(old.subjects, incoming.subjects) { it.id }, chapters = merged(old.chapters, incoming.chapters) { it.id },
            quizzes = merged(old.quizzes, incoming.quizzes) { it.id }, attempts = merged(old.attempts, incoming.attempts) { it.id },
            reviews = merged(old.reviews, incoming.reviews) { it.questionId }, reviewLogs = merged(old.reviewLogs, incoming.reviewLogs) { it.id },
            decks = merged(old.decks, incoming.decks) { it.id }, notes = merged(old.notes, incoming.notes) { it.id }, qaBanks = merged(old.qaBanks, incoming.qaBanks) { it.id },
            learningStates = merged(old.learningStates, incoming.learningStates) { it.itemId }, learningEvents = merged(old.learningEvents, incoming.learningEvents) { it.id },
            sessions = merged(old.sessions, incoming.sessions) { it.id }, plans = merged(old.plans, incoming.plans) { it.date }, ankiArchives = merged(old.ankiArchives, incoming.ankiArchives) { it.id },
            recallPolicies = merged(old.recallPolicies, incoming.recallPolicies) { "${it.scope.kind}:${it.scope.id}" }, examPresets = merged(old.examPresets, incoming.examPresets) { it.id }, workspace=old.workspace.merge(incoming.workspace))
        Portability.validate(combined)
        return incoming
    }
    suspend fun import(pack: StudyPack) = db.withTransaction {
        val incoming = validatedImport(pack, snapshotInternal())
        incoming.subjects.forEach { dao.put(SubjectRow(it.id, it.name, it.archived)) }
        incoming.chapters.forEach { dao.put(ChapterRow(it.id, it.subjectId, it.name)) }
        incoming.quizzes.forEach { dao.put(QuizRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
        incoming.attempts.forEach { dao.put(AttemptRow(it.id, PayloadStorage.encode(db, it))) }
        incoming.reviews.forEach { dao.put(ReviewRow(it.questionId, PayloadStorage.encode(db, it))) }
        incoming.reviewLogs.forEach { dao.put(ReviewLogRow(it.id, PayloadStorage.encode(db, it))) }
        ContentStorage.write(db, incoming)
        WorkspaceStorage.write(db,WorkspaceStorage.read(db).merge(incoming.workspace))
        val importedAt = System.currentTimeMillis()
        val today = java.time.LocalDate.now()
        val midnight = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (incoming.learningEvents.isNotEmpty() || incoming.reviewLogs.isNotEmpty() || incoming.learningStates.any { it.dueAt < midnight } || incoming.reviews.any { it.dueAt < midnight }) {
            db.featureSettingsDao().claim(RecallClaimRow("restored:$today", importedAt))
        }
    }
}
