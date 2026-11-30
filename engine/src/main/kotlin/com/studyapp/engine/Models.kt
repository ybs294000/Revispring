package com.studyapp.engine

import kotlinx.serialization.Serializable
import java.util.UUID

const val MAX_EPOCH_MILLIS = 253402300799000L
fun validTime(value: Long): Boolean = value in 0..MAX_EPOCH_MILLIS

fun newId(): String = UUID.randomUUID().toString()
private val idPattern = Regex("[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}")
fun validId(value: String): Boolean = idPattern.matches(value)
@Serializable data class Subject(val id: String = newId(), val name: String, val archived: Boolean = false)
@Serializable data class Chapter(val id: String = newId(), val subjectId: String, val name: String)
@Serializable enum class QuestionType(val label: String) {
    SINGLE("Single choice"), MULTIPLE("Multiple choice"), TRUE_FALSE("True / false"),
    NUMERICAL("Numerical"), FILL_BLANKS("Fill in blanks"), MATCHING("Matching"), ORDERING("Ordering"), DESCRIPTIVE("Descriptive");
    val isChoice: Boolean get() = this==SINGLE || this==MULTIPLE || this==TRUE_FALSE
}
@Serializable data class Option(val id: String = newId(), val text: String)
@Serializable data class Marking(val correct: Long = 1000, val wrong: Long = 0, val hintPenalty: Long = 0) {
    fun validate() {
        require(correct in 1..1_000_000_000) { "Correct points must be positive and at most 1,000,000" }
        require(wrong in -1_000_000_000..0) { "Wrong points must be zero or negative" }
        require(hintPenalty in 0..1_000_000_000) { "Hint penalty must be nonnegative" }
    }
}
@Serializable data class Question(
    val id: String = newId(), val prompt: String, val type: QuestionType = QuestionType.SINGLE,
    val options: List<Option> = emptyList(), val correctIds: Set<String> = emptySet(), val explanation: String = "",
    val hint: String = "", val marking: Marking? = null,
    val numerical: NumericalSpec? = null, val blanks: List<TextBlank> = emptyList(),
    val matching: MatchingSpec? = null, val correctOrder: List<String> = emptyList(),
    val descriptive: DescriptiveSpec? = null, val context: QuestionContext? = null,
) {
    fun validate() {
        require(validId(id) && prompt.isNotBlank()) { "Question needs an identifier and prompt" }
        require(prompt.length <= 100_000 && explanation.length <= 100_000 && hint.length <= 100_000) { "Question text too long" }
        require(numerical==null || type==QuestionType.NUMERICAL)
        require(blanks.isEmpty() || type==QuestionType.FILL_BLANKS)
        require(matching==null || type==QuestionType.MATCHING)
        require(correctOrder.isEmpty() || type==QuestionType.ORDERING)
        require(descriptive==null || type==QuestionType.DESCRIPTIVE)
        context?.validate()
        if(type.isChoice || type==QuestionType.ORDERING) {
            require(options.size in 2..12 && options.all {validId(it.id) && it.text.isNotBlank() && it.text.length<=20000}) {"Provide 2–12 nonempty options"}
            require(options.map {it.id}.distinct().size==options.size) {"Duplicate option identifiers"}
        } else require(options.isEmpty()) {"This question type does not use choice options"}
        if(type.isChoice) {
            require(correctIds.isNotEmpty() && options.map {it.id}.containsAll(correctIds)) {"Select valid correct answers"}
            require(type==QuestionType.MULTIPLE || correctIds.size==1) {"Select exactly one correct answer"}
            require(type!=QuestionType.TRUE_FALSE || (options.size==2 && options.map {it.text.lowercase(java.util.Locale.ROOT)}.toSet()==setOf("true","false"))) {"True/false requires True and False options"}
        } else {
            require(correctIds.isEmpty())
            when(type) {
                QuestionType.NUMERICAL -> requireNotNull(numerical) {"Provide a numerical answer"}.validate()
                QuestionType.FILL_BLANKS -> {require(blanks.size in 1..12 && blanks.map {it.id}.distinct().size==blanks.size);blanks.forEach {it.validate()}}
                QuestionType.MATCHING -> requireNotNull(matching) {"Provide matching pairs"}.validate()
                QuestionType.ORDERING -> require(correctOrder.size==options.size && correctOrder.toSet()==options.map {it.id}.toSet()) {"Provide a complete correct order"}
                QuestionType.DESCRIPTIVE -> requireNotNull(descriptive) {"Provide a model answer"}.validate()
                else -> error("Unknown assessment type")
            }
        }
        marking?.validate()
    }
}
@Serializable data class QuizConfig(
    val marking: Marking = Marking(), val partialCredit: Boolean = false,
    val allowNegativeTotal: Boolean = false, val hints: Boolean = true,
    val totalSeconds: Int = 0, val questionSeconds: Int = 0,
    val shuffleQuestions: Boolean = false, val shuffleOptions: Boolean = false,
    val immediateFeedback: Boolean = false, val passPercent: Int = 60,
) {
    fun validate() {
        marking.validate()
        require(totalSeconds in 0..604800 && questionSeconds in 0..86400) { "Invalid timer duration" }
        require(passPercent in 0..100) { "Passing percentage must be 0–100" }
    }
}
@Serializable data class Quiz(
    val id: String = newId(), val subjectId: String, val chapterId: String? = null,
    val title: String, val description: String = "", val questions: List<Question> = emptyList(),
    val config: QuizConfig = QuizConfig(),
) {
    fun validate(allowEmpty: Boolean = true) {
        require(validId(id) && validId(subjectId) && title.isNotBlank()) { "Quiz needs a title and subject" }
        require(title.length <= 300 && questions.size <= 2000) { "Quiz is too large" }
        require(allowEmpty || questions.isNotEmpty()) { "Add at least one question" }
        require(questions.map { it.id }.toSet().size == questions.size) { "Duplicate question identifiers" }
        config.validate(); questions.forEach { it.validate() };validateQuestionContexts(questions)
    }
}
@Serializable data class Answer(
    val selected: Set<String> = emptySet(), val hinted: Boolean = false,
    val text: String = "", val blanks: Map<String,String> = emptyMap(),
    val matches: Map<String,String> = emptyMap(), val order: List<String> = emptyList(),
    val selfMarkPermille: Int? = null,
) {
    val hasResponse: Boolean get()=selected.isNotEmpty() || text.isNotBlank() || blanks.values.any {it.isNotBlank()} || matches.isNotEmpty() || order.isNotEmpty()
}
@Serializable data class Attempt(
    val id: String = newId(), val quizId: String, val title: String,
    val questions: List<Question>, val config: QuizConfig, val startedAt: Long,
    val answers: Map<String, Answer> = emptyMap(), val locked: Set<String> = emptySet(),
    val gradingVersion: Int = 1, val gradeSnapshots: Map<String, Grade> = emptyMap(), val resultSnapshot: Result? = null,
    val index: Int = 0, val visitedAt: Map<String, Long> = emptyMap(), val finishedAt: Long? = null,
)
@Serializable data class Grade(val earned: Long, val maximum: Long, val correct: Boolean, val skipped: Boolean, val pending: Boolean=false, val selfAssessed: Boolean=false)
@Serializable data class Result(val earned: Long, val maximum: Long, val percent: Double, val passed: Boolean, val correct: Int, val skipped: Int, val pending: Int=0, val selfAssessed: Int=0)
@Serializable enum class Rating { AGAIN, HARD, GOOD, EASY }
@Serializable data class ReviewState(
    val questionId: String, val quizId: String, val dueAt: Long,
    val intervalDays: Int = 0, val easePermille: Int = 2500, val repetitions: Int = 0,
    val lapses: Int = 0, val lastReviewedAt: Long? = null,
 ) {
    fun validate() {
        require(validId(questionId) && validId(quizId) && validTime(dueAt) && intervalDays in 0..3650 && easePermille in 1300..3500 && repetitions >= 0 && lapses >= 0 && (lastReviewedAt == null || validTime(lastReviewedAt))) { "Invalid revision state" }
    }
}
@Serializable data class ReviewLog(val id: String = newId(), val questionId: String, val at: Long, val rating: Rating, val nextDueAt: Long, val source: String = "REVISION")
@Serializable enum class ThemeMode { SYSTEM, LIGHT, DARK }
@Serializable enum class ColorPalette { SKY, FOREST }
@Serializable data class Preferences(
    val theme: ThemeMode = ThemeMode.SYSTEM, val reminders: Boolean = false,
    val revisionEnabled: Boolean = true, val dueOnlyReminder: Boolean = true,
    val reminderHour: Int = 19, val reminderMinute: Int = 0,
    val quietStart: Int = 22, val quietEnd: Int = 7, val dailyReviewLimit: Int = 30,
    val defaults: QuizConfig = QuizConfig(),
    val quizRevision: Boolean = true, val flashcardRevision: Boolean = true, val noteRevision: Boolean = true, val qaRevision: Boolean = true, val sheetRevision: Boolean = true,
    val reflections: Boolean = true, val focusMinutes: Int = 25, val breakMinutes: Int = 5, val dailyFocusMinutes: Int = 60,
    val shuffleCards: Boolean = false, val planningReminders: Boolean = true, val timerNotifications: Boolean = false,
    val palette: ColorPalette = ColorPalette.SKY,
    val aiStudyProfile:AiStudyProfile=AiStudyProfile(),
    val reading:ReadingPreferences=ReadingPreferences(),val amoled:Boolean=false,val customAccent:String?=null,
    val goals:StudyGoals=StudyGoals(),val showAchievements:Boolean=false,val onboardingComplete:Boolean=false,
) {
    fun validate() {
        aiStudyProfile.validate();reading.validate();goals.validate();customAccent?.let(StudyAccent::parse)
        require(reminderHour in 0..23 && reminderMinute in 0..59 && quietStart in 0..23 && quietEnd in 0..23)
        require(dailyReviewLimit in 1..500 && focusMinutes in 1..480 && breakMinutes in 1..120 && dailyFocusMinutes in 1..1440); defaults.validate()
    }
}
@Serializable data class StudyPack(
    val format: String = "studyapp", val version: Int = 6,
    val subjects: List<Subject> = emptyList(), val chapters: List<Chapter> = emptyList(),
    val quizzes: List<Quiz> = emptyList(), val attempts: List<Attempt> = emptyList(),
    val reviews: List<ReviewState> = emptyList(), val reviewLogs: List<ReviewLog> = emptyList(),
    val preferences: Preferences? = null,
    val decks: List<Deck> = emptyList(), val notes: List<Note> = emptyList(), val qaBanks: List<QaBank> = emptyList(),
    val learningStates: List<LearningState> = emptyList(), val learningEvents: List<LearningEvent> = emptyList(),
    val sessions: List<StudySession> = emptyList(), val plans: List<DailyPlan> = emptyList(),
    val ankiArchives: List<AnkiArchive> = emptyList(),
    val recallPolicies: List<RecallPolicy> = emptyList(), val examPresets: List<ExamPreset> = emptyList(),
    val workspace: StudyWorkspace = StudyWorkspace(),
)
