package com.studyapp.android.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.studyapp.engine.*
import javax.inject.Inject
import javax.inject.Singleton

@Entity(tableName="workspace_state") data class WorkspaceRow(@PrimaryKey val id: String = "workspace", val payload: String)
@Dao interface WorkspaceDao {
    @Query("SELECT * FROM workspace_state WHERE id='workspace'") suspend fun state(): WorkspaceRow?
    @Upsert suspend fun put(row: WorkspaceRow)
}
internal object WorkspaceStorage {
    suspend fun read(db: StudyDatabase): StudyWorkspace = db.workspaceDao().state()?.let { PayloadStorage.decode<StudyWorkspace>(db,it.payload) } ?: StudyWorkspace()
    suspend fun write(db: StudyDatabase, value: StudyWorkspace) { db.workspaceDao().put(WorkspaceRow(payload=PayloadStorage.encode(db,value))) }
}
val MIGRATION_5_6 = object : Migration(5,6) {
    override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("CREATE TABLE IF NOT EXISTS `workspace_state` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))") }
}
@Singleton class WorkspaceRepository @Inject constructor(private val db: StudyDatabase, private val repository: StudyRepository) {
    suspend fun update(transform: (StudyWorkspace)->StudyWorkspace) = db.withTransaction {
        val pack=repository.snapshot();val next=transform(pack.workspace);Portability.validate(pack.copy(workspace=next));WorkspaceStorage.write(db,next)
    }
    suspend fun saveExam(next: Examination, expected: Examination?) = update { old ->
        require(old.examinations.find { it.id==next.id }==expected) { "This exam changed. Open it again before saving." }
        old.copy(examinations=old.examinations.filterNot { it.id==next.id }+next)
    }
    suspend fun applyPlan(exam: Examination, proposal: ExamPlanProposal, expected: List<DailyPlan>) = db.withTransaction {
        val pack=repository.snapshot();require(proposal.examId==exam.id);require(pack.workspace.examinations.find { it.id==exam.id }==exam) { "The syllabus changed. Generate a new proposal." }
        val plans=ExaminationPlanner.apply(proposal,expected,pack.plans);val dates=proposal.entries.map { it.date }.toSet()
        plans.filter { it.date in dates }.forEach { db.contentDao().put(DailyPlanRow(it.date,PayloadStorage.encode(db,it))) }
    }
    suspend fun addAudio(asset: StudyAttachment, note: AudioNote) = update { old ->
        require(old.attachments.find { it.id==asset.id }?.let { it.hasSameContent(asset) } != false) { "Attachment metadata conflict" }
        require(old.audioNotes.none { it.id==note.id })
        old.copy(attachments=if(old.attachments.any {it.id==asset.id})old.attachments else old.attachments+asset,audioNotes=old.audioNotes+note)
    }
    suspend fun saveAudio(next: AudioNote, expected: AudioNote) = update { old ->
        val current=old.audioNotes.find { it.id==expected.id }
        require(current?.copy(resumeMs=0)==expected.copy(resumeMs=0) && next.id==expected.id) { "This audio note changed. Reopen it before editing." }
        old.copy(audioNotes=old.audioNotes.map { if(it.id==next.id) next.copy(resumeMs=current!!.resumeMs) else it })
    }
    suspend fun savePlaylist(next: AudioPlaylist, expected: AudioPlaylist?) = update { old ->
        require(old.audioPlaylists.find { it.id==next.id }==expected) { "This playlist changed. Reopen it before editing." }
        old.copy(audioPlaylists=old.audioPlaylists.filterNot { it.id==next.id }+next)
    }
    /** Playback checkpoints cannot overwrite concurrent edits to titles or bookmarks. */
    suspend fun recordPosition(id: String,position: Long) = recordPositions(mapOf(id to position))
    suspend fun recordPositions(positions: Map<String,Long>) = db.withTransaction {
        if(positions.isEmpty())return@withTransaction
        val old=WorkspaceStorage.read(db);val assets=old.attachments.associateBy {it.id}
        val tracks=old.audioNotes.map {track ->
            val position=positions[track.id];val duration=assets[track.assetId]?.durationMs
            if(position!=null && duration!=null)track.copy(resumeMs=position.coerceIn(0,duration)) else track
        }
        if(tracks!=old.audioNotes)WorkspaceStorage.write(db,old.copy(audioNotes=tracks))
    }
}
