package com.studyapp.android.data

import com.studyapp.engine.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString

data class StudyLibrary(
    val decks: List<Deck> = emptyList(), val notes: List<Note> = emptyList(), val qaBanks: List<QaBank> = emptyList(),
    val learningStates: List<LearningState> = emptyList(), val learningEvents: List<LearningEvent> = emptyList(),
    val sessions: List<StudySession> = emptyList(), val plans: List<DailyPlan> = emptyList(),
    val ankiArchives: List<AnkiArchive> = emptyList(),
) { val items: List<LearningSnapshot> get() = LearningCatalog.items(decks, notes, qaBanks) }
internal object ContentStorage {
    private val json get() = Portability.json
    fun observe(db: StudyDatabase): kotlinx.coroutines.flow.Flow<StudyLibrary> {
        val dao = db.contentDao()
        val content = combine(dao.observeDeck(), dao.observeNote(), dao.observeQaBank()) { d,n,q -> StudyLibrary(
            decks = d.map { PayloadStorage.decode<Deck>(db, it.payload) }, notes = n.map { PayloadStorage.decode<Note>(db, it.payload) }, qaBanks = q.map { PayloadStorage.decode<QaBank>(db, it.payload) }) }
        val history = combine(dao.observeLearningState(), dao.observeLearningEvent(), dao.observeStudySession(), dao.observeDailyPlan()) { s,e,t,p -> StudyLibrary(
            learningStates = s.map { PayloadStorage.decode<LearningState>(db, it.payload) }, learningEvents = e.map { PayloadStorage.decode<LearningEvent>(db, it.payload) },
            sessions = t.map { PayloadStorage.decode<StudySession>(db, it.payload) }.sortedByDescending { it.startedAt }, plans = p.map { PayloadStorage.decode<DailyPlan>(db, it.payload) }) }
        val complete = combine(content, dao.observeAnkiArchive()) { c, a -> c.copy(ankiArchives = a.map { PayloadStorage.decode<AnkiArchive>(db, it.payload) }) }
        return combine(complete, history) { c,h -> c.copy(learningStates = h.learningStates, learningEvents = h.learningEvents, sessions = h.sessions, plans = h.plans) }
    }
    suspend fun snapshot(db: StudyDatabase): StudyLibrary {
        val d = db.contentDao()
        return StudyLibrary(d.allDeck().map { PayloadStorage.decode<Deck>(db, it.payload) }, d.allNote().map { PayloadStorage.decode<Note>(db, it.payload) }, d.allQaBank().map { PayloadStorage.decode<QaBank>(db, it.payload) },
            d.allLearningState().map { PayloadStorage.decode<LearningState>(db, it.payload) }, d.allLearningEvent().map { PayloadStorage.decode<LearningEvent>(db, it.payload) },
            d.allStudySession().map { PayloadStorage.decode<StudySession>(db, it.payload) }, d.allDailyPlan().map { PayloadStorage.decode<DailyPlan>(db, it.payload) }, d.allAnkiArchive().map { PayloadStorage.decode<AnkiArchive>(db, it.payload) })
    }
    suspend fun write(db: StudyDatabase, pack: StudyPack) {
        val d = db.contentDao()
        pack.ankiArchives.forEach { d.put(AnkiArchiveRow(it.id, PayloadStorage.encode(db, it))) }
        pack.decks.forEach { d.put(DeckRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
        pack.notes.forEach { d.put(NoteRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
        pack.qaBanks.forEach { d.put(QaBankRow(it.id, it.subjectId, PayloadStorage.encode(db, it))) }
        pack.learningStates.forEach { d.put(LearningStateRow(it.itemId, it.sourceId, PayloadStorage.encode(db, it))) }
        pack.learningEvents.forEach { d.put(LearningEventRow(it.id, PayloadStorage.encode(db, it))) }
        pack.sessions.forEach { d.put(StudySessionRow(it.id, PayloadStorage.encode(db, it))) }
        pack.plans.forEach { d.put(DailyPlanRow(it.date, PayloadStorage.encode(db, it))) }
    }
    suspend fun cleanupSubject(db: StudyDatabase, id: String) {
        val d = db.contentDao()
        val sources = d.allDeck().filter { it.subjectId == id }.map { it.id } + d.allNote().filter { it.subjectId == id }.map { it.id } + d.allQaBank().filter { it.subjectId == id }.map { it.id }
        sources.forEach { d.deleteSchedules(it) }
    }
    suspend fun detachChapter(db: StudyDatabase, id: String) {
        val d = db.contentDao()
        d.allDeck().map { PayloadStorage.decode<Deck>(db, it.payload) }.filter { it.chapterId == id }.forEach { val next = it.copy(chapterId = null); d.put(DeckRow(next.id, next.subjectId, PayloadStorage.encode(db, next))) }
        d.allNote().map { PayloadStorage.decode<Note>(db, it.payload) }.filter { it.chapterId == id }.forEach { val next = it.copy(chapterId = null); d.put(NoteRow(next.id, next.subjectId, PayloadStorage.encode(db, next))) }
        d.allQaBank().map { PayloadStorage.decode<QaBank>(db, it.payload) }.filter { it.chapterId == id }.forEach { val next = it.copy(chapterId = null); d.put(QaBankRow(next.id, next.subjectId, PayloadStorage.encode(db, next))) }
    }
}
