package com.studyapp.android.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "subjects") data class SubjectRow(@PrimaryKey val id: String, val name: String, val archived: Boolean)
@Entity(tableName = "chapters", foreignKeys = [ForeignKey(entity = SubjectRow::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)], indices = [Index("subjectId")])
data class ChapterRow(@PrimaryKey val id: String, val subjectId: String, val name: String)
@Entity(tableName = "quizzes", foreignKeys = [ForeignKey(entity = SubjectRow::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)], indices = [Index("subjectId")])
data class QuizRow(@PrimaryKey val id: String, val subjectId: String, val payload: String)
// Deliberately no quiz FK: deleting source content must preserve historical attempts.
@Entity(tableName = "attempts") data class AttemptRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "reviews") data class ReviewRow(@PrimaryKey val questionId: String, val payload: String)
@Entity(tableName = "review_logs") data class ReviewLogRow(@PrimaryKey val id: String, val payload: String)

@Dao interface StudyDao {
    @Query("SELECT * FROM subjects ORDER BY name COLLATE NOCASE") fun subjects(): Flow<List<SubjectRow>>
    @Query("SELECT * FROM chapters ORDER BY name COLLATE NOCASE") fun chapters(): Flow<List<ChapterRow>>
    @Query("SELECT * FROM quizzes") fun quizzes(): Flow<List<QuizRow>>
    @Query("SELECT * FROM attempts") fun attempts(): Flow<List<AttemptRow>>
    @Query("SELECT * FROM reviews") fun reviews(): Flow<List<ReviewRow>>
    @Query("SELECT * FROM review_logs") fun logs(): Flow<List<ReviewLogRow>>
    @Query("SELECT * FROM subjects") suspend fun allSubjects(): List<SubjectRow>
    @Query("SELECT * FROM chapters") suspend fun allChapters(): List<ChapterRow>
    @Query("SELECT * FROM quizzes") suspend fun allQuizzes(): List<QuizRow>
    @Query("SELECT * FROM attempts") suspend fun allAttempts(): List<AttemptRow>
    @Query("SELECT * FROM reviews") suspend fun allReviews(): List<ReviewRow>
    @Query("SELECT * FROM review_logs") suspend fun allLogs(): List<ReviewLogRow>
    @Query("SELECT * FROM attempts WHERE id = :id") suspend fun attempt(id: String): AttemptRow?
    @Query("SELECT * FROM quizzes WHERE id = :id") suspend fun quiz(id: String): QuizRow?
    @Query("SELECT * FROM reviews WHERE questionId = :id") suspend fun review(id: String): ReviewRow?
    @Upsert suspend fun put(row: SubjectRow)
    @Upsert suspend fun put(row: ChapterRow)
    @Upsert suspend fun put(row: QuizRow)
    @Upsert suspend fun put(row: AttemptRow)
    @Upsert suspend fun put(row: ReviewRow)
    @Upsert suspend fun put(row: ReviewLogRow)
    @Query("DELETE FROM subjects WHERE id = :id") suspend fun deleteSubject(id: String)
    @Query("DELETE FROM chapters WHERE id = :id") suspend fun deleteChapter(id: String)
    @Query("DELETE FROM quizzes WHERE id = :id") suspend fun deleteQuiz(id: String)
    @Query("DELETE FROM reviews WHERE questionId = :id") suspend fun deleteReview(id: String)
}
@Database(entities = [SubjectRow::class, ChapterRow::class, QuizRow::class, AttemptRow::class, ReviewRow::class, ReviewLogRow::class, DeckRow::class, NoteRow::class, QaBankRow::class, LearningStateRow::class, LearningEventRow::class, StudySessionRow::class, DailyPlanRow::class, PayloadPart::class, AnkiArchiveRow::class, RecallPolicyRow::class, ExamPresetRow::class, RecallClaimRow::class, WorkspaceRow::class], version = 6, exportSchema = true)
abstract class StudyDatabase : RoomDatabase() { abstract fun dao(): StudyDao; abstract fun contentDao(): ContentDao; abstract fun payloadDao(): PayloadDao; abstract fun featureSettingsDao(): FeatureSettingsDao; abstract fun workspaceDao(): WorkspaceDao }
