package com.studyapp.android.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "decks", foreignKeys = [ForeignKey(entity = SubjectRow::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)], indices = [Index("subjectId")])
data class DeckRow(@PrimaryKey val id: String, val subjectId: String, val payload: String)
@Entity(tableName = "notes", foreignKeys = [ForeignKey(entity = SubjectRow::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)], indices = [Index("subjectId")])
data class NoteRow(@PrimaryKey val id: String, val subjectId: String, val payload: String)
@Entity(tableName = "qa_banks", foreignKeys = [ForeignKey(entity = SubjectRow::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)], indices = [Index("subjectId")])
data class QaBankRow(@PrimaryKey val id: String, val subjectId: String, val payload: String)
@Entity(tableName = "learning_states", indices = [Index("sourceId")])
data class LearningStateRow(@PrimaryKey val itemId: String, val sourceId: String, val payload: String)
@Entity(tableName = "learning_events") data class LearningEventRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "study_sessions") data class StudySessionRow(@PrimaryKey val id: String, val payload: String)
@Entity(tableName = "daily_plans") data class DailyPlanRow(@PrimaryKey val date: String, val payload: String)

@Dao interface ContentDao {
    @Query("SELECT * FROM anki_archives") fun observeAnkiArchive(): Flow<List<AnkiArchiveRow>>
    @Query("SELECT * FROM anki_archives") suspend fun allAnkiArchive(): List<AnkiArchiveRow>
    @Upsert suspend fun put(row: AnkiArchiveRow)
    @Query("DELETE FROM anki_archives WHERE id = :id") suspend fun deleteAnkiArchive(id: String)
    @Query("SELECT * FROM decks") fun observeDeck(): Flow<List<DeckRow>>
    @Query("SELECT * FROM decks") suspend fun allDeck(): List<DeckRow>
    @Query("SELECT * FROM decks WHERE id = :id") suspend fun getDeck(id: String): DeckRow?
    @Upsert suspend fun put(row: DeckRow)
    @Query("DELETE FROM decks WHERE id = :id") suspend fun deleteDeck(id: String)
    @Query("SELECT * FROM notes") fun observeNote(): Flow<List<NoteRow>>
    @Query("SELECT * FROM notes") suspend fun allNote(): List<NoteRow>
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun getNote(id: String): NoteRow?
    @Upsert suspend fun put(row: NoteRow)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun deleteNote(id: String)
    @Query("SELECT * FROM qa_banks") fun observeQaBank(): Flow<List<QaBankRow>>
    @Query("SELECT * FROM qa_banks") suspend fun allQaBank(): List<QaBankRow>
    @Query("SELECT * FROM qa_banks WHERE id = :id") suspend fun getQaBank(id: String): QaBankRow?
    @Upsert suspend fun put(row: QaBankRow)
    @Query("DELETE FROM qa_banks WHERE id = :id") suspend fun deleteQaBank(id: String)
    @Query("SELECT * FROM learning_states") fun observeLearningState(): Flow<List<LearningStateRow>>
    @Query("SELECT * FROM learning_states") suspend fun allLearningState(): List<LearningStateRow>
    @Query("SELECT * FROM learning_states WHERE itemId = :id") suspend fun getLearningState(id: String): LearningStateRow?
    @Upsert suspend fun put(row: LearningStateRow)
    @Upsert suspend fun putLearningStates(rows: List<LearningStateRow>)
    @Query("DELETE FROM learning_states WHERE itemId = :id") suspend fun deleteLearningState(id: String)
    @Query("SELECT * FROM learning_events") fun observeLearningEvent(): Flow<List<LearningEventRow>>
    @Query("SELECT * FROM learning_events") suspend fun allLearningEvent(): List<LearningEventRow>
    @Query("SELECT * FROM learning_events WHERE id = :id") suspend fun getLearningEvent(id: String): LearningEventRow?
    @Upsert suspend fun put(row: LearningEventRow)
    @Query("DELETE FROM learning_events WHERE id = :id") suspend fun deleteLearningEvent(id: String)
    @Query("SELECT * FROM study_sessions") fun observeStudySession(): Flow<List<StudySessionRow>>
    @Query("SELECT * FROM study_sessions") suspend fun allStudySession(): List<StudySessionRow>
    @Query("SELECT * FROM study_sessions WHERE id = :id") suspend fun getStudySession(id: String): StudySessionRow?
    @Upsert suspend fun put(row: StudySessionRow)
    @Query("DELETE FROM study_sessions WHERE id = :id") suspend fun deleteStudySession(id: String)
    @Query("SELECT * FROM daily_plans") fun observeDailyPlan(): Flow<List<DailyPlanRow>>
    @Query("SELECT * FROM daily_plans") suspend fun allDailyPlan(): List<DailyPlanRow>
    @Query("SELECT * FROM daily_plans WHERE date = :id") suspend fun getDailyPlan(id: String): DailyPlanRow?
    @Upsert suspend fun put(row: DailyPlanRow)
    @Query("DELETE FROM daily_plans WHERE date = :id") suspend fun deleteDailyPlan(id: String)
    @Query("DELETE FROM learning_states WHERE sourceId = :id") suspend fun deleteSchedules(id: String)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `decks` (`id` TEXT NOT NULL, `subjectId` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_decks_subjectId` ON `decks` (`subjectId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` TEXT NOT NULL, `subjectId` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `qa_banks` (`id` TEXT NOT NULL, `subjectId` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_qa_banks_subjectId` ON `qa_banks` (`subjectId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `learning_states` (`itemId` TEXT NOT NULL, `sourceId` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`itemId`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_states_sourceId` ON `learning_states` (`sourceId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `learning_events` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `study_sessions` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `daily_plans` (`date` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`date`))")
    }
}
