package com.studyapp.android.features.app

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject

 data class AppState(val library: Library = Library(), val preferences: Preferences = Preferences(), val loaded: Boolean = false)
@HiltViewModel class AppViewModel @Inject constructor(
    val repository: StudyRepository, private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val state = combine(repository.library, settings.preferences) { l, p -> AppState(l, p, true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppState())
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val pendingImport = MutableStateFlow<StudyPack?>(null)
    val now = MutableStateFlow(System.currentTimeMillis())
    init {
        viewModelScope.launch {
            while (isActive) {
                now.value = System.currentTimeMillis()
                state.value.library.attempts.filter { it.finishedAt == null }.forEach { a ->
                    runCatching { repository.changeAttempt(a.id, state.value.preferences.revisionEnabled, now.value) { it } }
                        .onFailure { message.value = it.message ?: "Could not save timer state" }
                }
                delay(1000)
            }
        }
    }
    fun task(success: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            busy.value = true
            try { withContext(Dispatchers.IO) { block() }; if (success != null) message.value = success }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Something went wrong. Try again." }
            finally { busy.value = false }
        }
    }
    fun preferences(transform: (Preferences) -> Preferences) = task { settings.update(transform) }
    fun start(quiz: Quiz, config: QuizConfig, onStarted: (String) -> Unit) {
        viewModelScope.launch {
            try { val a = withContext(Dispatchers.IO) { repository.start(quiz, config, System.currentTimeMillis()) }; onStarted(a.id) }
            catch (e: Exception) { message.value = e.message ?: "Could not start quiz" }
        }
    }
    fun saveQuiz(quiz: Quiz, onSaved: () -> Unit) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { repository.save(quiz) }; onSaved() }
            catch (e: Exception) { message.value = e.message ?: "Could not save quiz" }
        }
    }
    fun retry(id: String, onStarted: (String) -> Unit) {
        viewModelScope.launch {
            try { val a = withContext(Dispatchers.IO) { repository.retry(id, System.currentTimeMillis()) }; onStarted(a.id) }
            catch (e: Exception) { message.value = e.message ?: "Could not retry" }
        }
    }
    fun change(id: String, action: (Attempt, Long) -> Attempt) {
        viewModelScope.launch {
            try {
                val time = System.currentTimeMillis()
                repository.changeAttempt(id, state.value.preferences.revisionEnabled, time) { action(it, time) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Could not save your answer" }
        }
    }
    fun previewImport(uri: Uri) = task {
        val text = read(uri)
        pendingImport.value = Portability.decode(text)
    }
    fun confirmImport(restorePreferences: Boolean) = task("Import complete") {
        val pack = pendingImport.value ?: error("Choose a file first")
        repository.import(pack)
        pack.preferences?.let { prefs -> if (restorePreferences) settings.update { prefs } }
        pendingImport.value = null
    }
    private fun read(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(out.size() + count <= Portability.MAX_BYTES) { "File exceeds 20 MB" }
                out.write(buffer, 0, count)
            }
            out.toByteArray() } ?: error("Unable to open file")
        require(bytes.size <= Portability.MAX_BYTES) { "File exceeds 20 MB" }
        return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    }
    fun importCsv(uri: Uri, quizId: String) = task("Questions imported") {
        val questions = QuizCsv.decode(read(uri))
        val quiz = repository.snapshot().quizzes.find { it.id == quizId } ?: error("Quiz no longer exists")
        repository.save(quiz.copy(questions = quiz.questions + questions))
    }
    fun export(uri: Uri, quizId: String? = null, csv: Boolean = false) = task("Export saved") {
        val pack = repository.snapshot(state.value.preferences)
        val quiz = quizId?.let { id -> pack.quizzes.find { it.id == id } ?: error("Quiz no longer exists") }
        val text = when {
            csv && quiz != null -> QuizCsv.encode(quiz.questions)
            quiz != null -> Portability.encode(StudyPack(subjects = pack.subjects.filter { it.id == quiz.subjectId }, chapters = pack.chapters.filter { it.id == quiz.chapterId }, quizzes = listOf(quiz)))
            else -> Portability.encode(pack)
        }
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: error("Unable to write file")
    }
    fun demo() = task("Sample quiz added") {
        val s = Subject(name = "A little curiosity")
        val q = Quiz(subjectId = s.id, title = "Everyday science", description = "A short sample to explore the quiz experience.", questions = listOf(
            Question(prompt = "Which planet is known as the Red Planet?", options = listOf(Option("mars", "Mars"), Option("venus", "Venus"), Option("earth", "Earth"), Option("neptune", "Neptune")), correctIds = setOf("mars"), hint = "Its name belongs to a Roman god of war.", explanation = "Iron oxide on the surface gives Mars its reddish appearance."),
            Question(prompt = "Which of these are renewable energy sources?", type = QuestionType.MULTIPLE, options = listOf(Option("solar", "Solar"), Option("wind", "Wind"), Option("coal", "Coal"), Option("gas", "Natural gas")), correctIds = setOf("solar", "wind"), explanation = "Solar and wind are naturally replenished. Coal and natural gas are fossil fuels."),
            Question(prompt = "Sound can travel through a vacuum.", type = QuestionType.TRUE_FALSE, options = listOf(Option("true", "True"), Option("false", "False")), correctIds = setOf("false"), explanation = "Sound needs a medium such as air, water or a solid to propagate."),
        ))
        repository.import(StudyPack(subjects = listOf(s), quizzes = listOf(q)))
    }
}
