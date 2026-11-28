package com.studyapp.engine

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object Portability {
    const val MAX_BYTES = 20 * 1024 * 1024
    val json = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = false }
    fun encode(pack: StudyPack): String {
        validate(pack)
        return json.encodeToString(pack.copy(version = 6)).also { require(it.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Backup exceeds the 20 MB format limit" } }
    }
    fun decode(text: String): StudyPack {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "File exceeds 20 MB" }
        val pack = json.decodeFromString<StudyPack>(text.removePrefix("\uFEFF")).also(::validate)
        val pauses = if (pack.version < 5) LegacyAnkiPauses.policies(pack.ankiArchives, pack.decks, pack.learningStates.map { it.itemId }.toSet()) else pack.recallPolicies
        return pack.copy(version = 6, recallPolicies = pauses)
    }
    fun validate(p: StudyPack) {
        require(p.format == "studyapp" && p.version in 1..6) { "Unsupported StudyApp format/version" }
        fun <T> unique(xs: List<T>, id: (T) -> String) {
            require(xs.size <= 50_000 && xs.map(id).all(::validId) && xs.map(id).toSet().size == xs.size) { "Duplicate/empty identifiers or too many records" }
        }
        unique(p.subjects) { it.id }; unique(p.chapters) { it.id }; unique(p.quizzes) { it.id }
        unique(p.attempts) { it.id }; unique(p.reviews) { it.questionId }; unique(p.reviewLogs) { it.id }
        val subjects = p.subjects.map { it.id }.toSet()
        val chapters = p.chapters.associateBy { it.id }
        require(p.subjects.all { it.name.isNotBlank() && it.name.length <= 300 }) { "Invalid subject name" }
        require(p.chapters.all { it.subjectId in subjects && it.name.isNotBlank() && it.name.length <= 300 }) { "Invalid chapter" }
        p.quizzes.forEach { q ->
            q.validate()
            require(q.subjectId in subjects && (q.chapterId == null || chapters[q.chapterId]?.subjectId == q.subjectId)) { "Quiz has missing subject/chapter" }
        }
        val allQuestions = p.quizzes.flatMap { it.questions }
        unique(allQuestions) { it.id }
        p.attempts.forEach(::validateAttempt)
        val quizMap = p.quizzes.associateBy { it.id }
        require(p.reviews.all { r ->
            quizMap[r.quizId]?.questions?.any { it.id == r.questionId } == true &&
                runCatching { r.validate() }.isSuccess
        }) { "Invalid revision state" }
        require(p.reviewLogs.all { validTime(it.at) && validTime(it.nextDueAt) && it.nextDueAt >= it.at && validId(it.questionId) && it.source in setOf("QUIZ", "REVISION") }) { "Invalid review log" }
        if (p.version == 1) require(p.decks.isEmpty() && p.notes.isEmpty() && p.qaBanks.isEmpty() && p.learningStates.isEmpty() && p.learningEvents.isEmpty() && p.sessions.isEmpty() && p.plans.isEmpty()) { "New study content requires format v2" }
        unique(p.decks) { it.id }; unique(p.notes) { it.id }; unique(p.qaBanks) { it.id }
        unique(p.learningStates) { it.itemId }; unique(p.learningEvents) { it.id }; unique(p.sessions) { it.id }
        require(p.plans.size <= 5000 && p.plans.map { it.date }.distinct().size == p.plans.size) { "Duplicate/too many daily plans" }
        fun location(subject: String, chapter: String?) { require(subject in subjects && (chapter == null || chapters[chapter]?.subjectId == subject)) { "Study content has missing subject/chapter" } }
        p.decks.forEach { it.validate(); location(it.subjectId, it.chapterId) }
        unique(p.ankiArchives) { it.id }; p.ankiArchives.forEach { it.validate() }
        if (p.version < 4) require(p.ankiArchives.isEmpty() && p.decks.all { it.ankiArchiveId == null && it.cards.all { c -> c.ankiOrigin == null } }) { "Anki provenance requires format v4" }
        if(p.version < 6) require(p.decks.all { d -> d.cards.all { it.native == null && it.typed == null && it.frontAudio == null && it.backAudio == null } } && p.learningEvents.all { it.snapshot.typed == null && it.snapshot.frontAudio == null && it.snapshot.backAudio == null }) { "Native advanced flashcards require format v6" }
        val archives = p.ankiArchives.associateBy { it.id }
        val archiveModels = p.ankiArchives.associate { a ->
            val types = a.models.associateBy { it.id }
            a.id to a.notes.associate { it.id to types.getValue(it.modelId) }
        }
        p.decks.forEach { deck ->
            val archive = deck.ankiArchiveId?.let { requireNotNull(archives[it]) { "Missing Anki provenance archive" } }
            deck.cards.forEach { card -> card.ankiOrigin?.let { origin ->
                val source = requireNotNull(archive) { "Missing Anki provenance archive" }
                val original = source.cards[card.id]
                require(original != null && original.noteId == origin.noteId) { "Missing Anki card provenance" }
                val model = archiveModels.getValue(source.id).getValue(original.noteId)
                require(origin.templateOrdinal == (if (model.cloze) 0 else original.ordinal) && origin.clozeOrdinal == (if (model.cloze) original.ordinal + 1 else null)) { "Anki card provenance ordinal mismatch" }
            } }
        }
        p.notes.forEach { it.validate(); location(it.subjectId, it.chapterId) }
        p.qaBanks.forEach { it.validate(); location(it.subjectId, it.chapterId) }
        val content = LearningCatalog.items(p.decks, p.notes, p.qaBanks)
        require((p.decks.flatMap { it.cards }.map { it.id } + p.notes.map { it.id } + p.qaBanks.flatMap { it.questions }.map { it.id } + allQuestions.map { it.id }).let { it.distinct().size == it.size }) { "Duplicate learning item identifiers" }
        require((p.quizzes.map { it.id } + p.decks.map { it.id } + p.notes.map { it.id } + p.qaBanks.map { it.id } + p.workspace.examinations.map { it.id } + p.workspace.audioNotes.map { it.id } + p.workspace.audioPlaylists.map { it.id } + p.workspace.documents.map { it.id }).let { it.distinct().size == it.size }) { "Duplicate content collection identifiers" }
        val itemMap = content.associateBy { it.itemId }
        p.learningStates.forEach { state ->
            state.validate()
            require(itemMap[state.itemId]?.let { it.sourceId == state.sourceId && it.kind == state.kind } == true) { "Learning schedule references missing content" }
        }
        p.learningEvents.forEach { it.validate() }
        if (p.version < 3) require(p.sessions.none { it.timerCompletedAt != null || it.completionHandled } && p.preferences?.timerNotifications != true) { "Timer alert state requires format v3" }
        p.sessions.forEach { it.validate() }
        require(p.sessions.count { it.finishedAt == null } <= 1) { "Only one unfinished study timer is allowed" }
        p.plans.forEach { it.validate() }
        if (p.version < 5) require(p.recallPolicies.isEmpty() && p.examPresets.isEmpty()) { "Scoped recall and exam presets require format v5" }
        RecallPolicies.validate(p.recallPolicies); ExamPresets.validate(p.examPresets)
        val scopes = RecallPolicies.scopes(p)
        require(p.recallPolicies.all { it.scope in scopes }) { "Recall policy refers to missing content" }
        require(p.version>=6 || p.workspace==StudyWorkspace()) { "Extended workspace requires format v6" }
        p.workspace.validate(p.subjects,p.chapters)
        RecoveryState.validate(p)
        AudioCards.validate(p)
        AssessmentHistory.validate(p.workspace.assessments,p.attempts)
        if(p.version<6)require((p.quizzes.flatMap {it.questions}+p.attempts.flatMap {it.questions}).all {it.type.isChoice && it.context==null} && p.attempts.all {it.gradingVersion==1}) {"Advanced assessment requires format v6"}
        p.preferences?.validate()
    }
    fun validateAttempt(a: Attempt) {
        require(validId(a.id) && validId(a.quizId) && a.title.isNotBlank() && a.title.length <= 300) { "Invalid attempt" }
        require(a.questions.isNotEmpty() && a.questions.size <= 2000 && a.index in a.questions.indices) { "Invalid attempt questions/index" }
        a.questions.forEach { it.validate() }; a.config.validate()
        val ids = a.questions.map { it.id }.toSet()
        require(ids.size == a.questions.size && ids.containsAll(a.answers.keys) && ids.containsAll(a.locked) && ids.containsAll(a.visitedAt.keys)) { "Invalid attempt references" }
        require(validTime(a.startedAt) && (a.finishedAt == null || (validTime(a.finishedAt) && a.finishedAt >= a.startedAt))) { "Invalid attempt timestamps" }
        require(a.visitedAt.values.all { validTime(it) && it >= a.startedAt && (a.finishedAt == null || it <= a.finishedAt) }) { "Invalid visit timestamps" }
        require(a.gradingVersion in 1..2 && (a.gradingVersion==2 || a.questions.all {it.type.isChoice})) { "Unsupported grading version" }
        validateQuestionContexts(a.questions)
        require(a.config.immediateFeedback || a.answers.values.none {it.selfMarkPermille!=null}) {"Delayed self-assessment belongs in an immutable revision"}
        a.questions.forEach { Grading.question(it, a.answers[it.id] ?: Answer(), a.config) }
        if (a.finishedAt != null) {
            require(a.resultSnapshot == Grading.calculate(a)) { "Result snapshot does not match the grading policy" }
            require(a.gradeSnapshots == a.questions.associate { it.id to Grading.question(it, a.answers[it.id] ?: Answer(), a.config) }) { "Invalid per-question grade snapshots" }
        } else require(a.resultSnapshot == null && a.gradeSnapshots.isEmpty()) { "Unfinished attempt contains final grades" }
    }
}

/** RFC4180 quoting with CRLF output; columns use JSON for nested values. */
object QuizCsv {
    val header = listOf("studyapp_csv_version", "id", "type", "prompt", "options_json", "correct_ids_json", "explanation", "hint", "marking_json")
    val headerV2=header+"question_extras_json"
    fun encode(questions: List<Question>): String {
        questions.forEach {it.validate()}
        val advanced=questions.any {!it.type.isChoice || it.context!=null};val version=if(advanced)"2" else "1"
        val rows=listOf(if(advanced)headerV2 else header)+questions.map {q->
            val cells=listOf(version,q.id,q.type.name,q.prompt,Portability.json.encodeToString(q.options),Portability.json.encodeToString(q.correctIds),q.explanation,q.hint,q.marking?.let {Portability.json.encodeToString(it)} ?: "")
            if(advanced)cells+Portability.json.encodeToString(QuestionExtras.from(q)) else cells
        }
        return rows.joinToString("\r\n") {row->row.joinToString(",") {"\"${it.replace("\"","\"\"") }\""}}+"\r\n"
    }
    fun decode(text: String): List<Question> {
        require(text.toByteArray(Charsets.UTF_8).size<=Portability.MAX_BYTES) {"File exceeds 20 MB"}
        val rows=parse(text.removePrefix("\uFEFF"));val selected=rows.firstOrNull()
        require(selected==header || selected==headerV2) {"CSV header must match the StudyApp v1 or v2 template"}
        val advanced=selected==headerV2;require(rows.size<=2001) {"Maximum 2000 questions per CSV"}
        return rows.drop(1).mapIndexed {index,cells->
            require(cells.size==selected.size && cells[0]==if(advanced)"2" else "1") {"Invalid CSV row ${index+2}"}
            val type=QuestionType.valueOf(cells[2]);require(advanced || type.isChoice) {"Advanced questions need CSV v2"}
            val q=Question(id=cells[1],type=type,prompt=cells[3],options=Portability.json.decodeFromString(cells[4]),correctIds=Portability.json.decodeFromString(cells[5]),explanation=cells[6],hint=cells[7],marking=cells[8].takeIf {it.isNotBlank()}?.let {Portability.json.decodeFromString<Marking>(it)})
            (if(advanced)Portability.json.decodeFromString<QuestionExtras>(cells[9]).apply(q) else q).also {it.validate()}
        }.also {require(it.map {q->q.id}.distinct().size==it.size) {"Duplicate question identifiers"};validateQuestionContexts(it)}
    }
    internal fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val cell = StringBuilder()
        var quoted = false; var closed = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else { quoted = false; closed = true }
                } else cell.append(c)
            } else when (c) {
                '"' -> { require(cell.isEmpty() && !closed) { "Invalid quote in CSV" }; quoted = true }
                ',' -> { row.add(cell.toString()); cell.clear(); closed = false }
                '\r', '\n' -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString()); rows.add(row); row = mutableListOf(); cell.clear(); closed = false
                }
                else -> { require(!closed) { "Text after closing CSV quote" }; cell.append(c) }
            }
            i++
        }
        require(!quoted) { "Unclosed CSV quote" }
        if (cell.isNotEmpty() || row.isNotEmpty() || closed) { row.add(cell.toString()); rows.add(row) }
        return rows
    }
}
