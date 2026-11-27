package com.studyapp.engine

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.random.Random

object Grading {
    fun question(q: Question, a: Answer, config: QuizConfig): Grade {
        if(!q.type.isChoice)return AdvancedGrading.question(q,a,config)
        q.validate(); config.validate();a.validateFor(q)
        require(q.options.map { it.id }.containsAll(a.selected)) { "Answer contains an unknown option" }
        require(q.type == QuestionType.MULTIPLE || a.selected.size <= 1) { "Only one answer is allowed" }
        val m = q.marking ?: config.marking
        val skipped = a.selected.isEmpty()
        val correct = a.selected == q.correctIds
        var points = when {
            skipped -> 0L
            correct -> m.correct
            q.type == QuestionType.MULTIPLE && config.partialCredit -> {
                val hits = a.selected.count { it in q.correctIds }
                val misses = a.selected.size - hits
                val incorrectCount = q.options.size - q.correctIds.size
                val fraction = BigDecimal(hits).divide(BigDecimal(q.correctIds.size), 12, RoundingMode.HALF_UP)
                    .subtract(if (incorrectCount == 0) BigDecimal.ZERO else BigDecimal(misses).divide(BigDecimal(incorrectCount), 12, RoundingMode.HALF_UP))
                    .coerceIn(BigDecimal.ZERO, BigDecimal.ONE)
                if (fraction.signum() == 0) m.wrong else fraction.multiply(BigDecimal(m.correct)).setScale(0, RoundingMode.HALF_UP).longValueExact()
            }
            else -> m.wrong
        }
        if (!skipped && a.hinted && config.hints) points -= m.hintPenalty
        return Grade(points, m.correct, correct, skipped)
    }
    fun result(a: Attempt): Result = a.resultSnapshot ?: calculate(a)
    fun calculate(a: Attempt): Result {
        require(a.gradingVersion in 1..2 && (a.gradingVersion==2 || a.questions.all {it.type.isChoice})) { "Unsupported grading version" }
        val grades = a.questions.map { question(it, a.answers[it.id] ?: Answer(), a.config) }
        val sum = grades.sumOf { it.earned }
        val earned = if (a.config.allowNegativeTotal) sum else sum.coerceAtLeast(0)
        val max = grades.sumOf { it.maximum }
        val percent = if (max == 0L) 0.0 else (earned.toDouble() * 100 / max).coerceIn(0.0, 100.0)
        return Result(earned, max, percent, grades.none {it.pending} && percent >= a.config.passPercent, grades.count { it.correct }, grades.count { it.skipped },grades.count {it.pending},grades.count {it.selfAssessed})
    }
}

object QuizEngine {
    fun start(quiz: Quiz, config: QuizConfig = quiz.config, now: Long, random: Random = Random.Default): Attempt {
        quiz.validate(false); config.validate(); require(validTime(now))
        val ordered = if (config.shuffleQuestions) quiz.questions.shuffled(random) else quiz.questions
        val qs=ordered.map {q->q.copy(options=if(config.shuffleOptions || q.type==QuestionType.ORDERING)q.options.shuffled(random) else q.options,matching=q.matching?.let {if(config.shuffleOptions)it.copy(left=it.left.shuffled(random),right=it.right.shuffled(random)) else it})}
        return Attempt(quizId = quiz.id, title = quiz.title, questions = qs, config = config, startedAt = now, visitedAt = mapOf(qs.first().id to now),gradingVersion=if(qs.any {!it.type.isChoice || it.context!=null})2 else 1)
    }
    fun totalDeadline(a: Attempt): Long? = a.config.totalSeconds.takeIf { it > 0 }?.let { minOf(MAX_EPOCH_MILLIS, a.startedAt + it * 1000L) }
    fun questionDeadline(a: Attempt, id: String): Long? = a.config.questionSeconds.takeIf { it > 0 }?.let { seconds -> a.visitedAt[id]?.let { minOf(MAX_EPOCH_MILLIS, it + seconds * 1000L) } }
    fun tick(a: Attempt, now: Long): Attempt {
        if (a.finishedAt != null) return a
        totalDeadline(a)?.let { if (now >= it) return completed(a, it) }
        val expired = a.questions.filter { q -> questionDeadline(a, q.id)?.let { now >= it } == true }.map { it.id }.toSet()
        return if (expired.all { it in a.locked }) a else a.copy(locked = a.locked + expired)
    }
    fun select(a: Attempt, optionId: String, now: Long): Attempt {
        val current = tick(a, now)
        val q = current.questions[current.index]
        if (current.finishedAt != null || q.id in current.locked) return current
        require(q.type.isChoice) {"This question uses a structured answer"}
        require(q.options.any { it.id == optionId })
        val old = current.answers[q.id] ?: Answer()
        val ids = if (q.type == QuestionType.MULTIPLE) {
            if (optionId in old.selected) old.selected - optionId else old.selected + optionId
        } else setOf(optionId)
        return current.copy(answers = current.answers + (q.id to old.copy(selected = ids)))
    }
    fun answer(a: Attempt,response: Answer,now: Long): Attempt = answerQuestion(a,a.questions[a.index].id,response,now)
    fun answerQuestion(a: Attempt,questionId: String,response: Answer,now: Long): Attempt {
        val current=tick(a,now);val q=current.questions.find {it.id==questionId} ?: error("Question unavailable")
        if(current.finishedAt!=null || q.id in current.locked)return current
        require(q.id in current.visitedAt) {"Visit the question before answering"}
        require(!q.type.isChoice && response.selfMarkPermille==null) {"Use the choice or self-assessment action"}
        val value=response.copy(hinted=current.answers[q.id]?.hinted ?: false);Grading.question(q,value,current.config)
        return current.copy(answers=current.answers+(q.id to value))
    }
    fun selfAssess(a: Attempt,scorePermille: Int,now: Long): Attempt {
        val current=tick(a,now);val q=current.questions[current.index]
        if(current.finishedAt!=null)return current
        require(current.config.immediateFeedback && q.id in current.locked && q.type==QuestionType.DESCRIPTIVE && scorePermille in 0..1000)
        val old=requireNotNull(current.answers[q.id]);require(old.text.isNotBlank())
        return current.copy(answers=current.answers+(q.id to old.copy(selfMarkPermille=scorePermille)))
    }
    fun hint(a: Attempt, now: Long): Attempt {
        val current = tick(a, now); val q = current.questions[current.index]
        if (current.finishedAt != null || q.id in current.locked || !current.config.hints || q.hint.isBlank()) return current
        return current.copy(answers = current.answers + (q.id to (current.answers[q.id] ?: Answer()).copy(hinted = true)))
    }
    fun check(a: Attempt, now: Long): Attempt {
        val current = tick(a, now)
        if (current.finishedAt != null || !current.config.immediateFeedback) return current
        return current.copy(locked = current.locked + current.questions[current.index].id)
    }
    fun navigate(a: Attempt, index: Int, now: Long): Attempt {
        val current = tick(a, now)
        if (current.finishedAt != null) return current
        require(index in current.questions.indices)
        val q = current.questions[index]
        return current.copy(index = index, visitedAt = current.visitedAt + (q.id to (current.visitedAt[q.id] ?: now)))
    }
    private fun completed(a: Attempt, at: Long): Attempt = a.copy(
        finishedAt = at, resultSnapshot = Grading.calculate(a),
        gradeSnapshots = a.questions.associate { it.id to Grading.question(it, a.answers[it.id] ?: Answer(), a.config) },
    )
    fun finish(a: Attempt, now: Long): Attempt = tick(a, now).let { if (it.finishedAt != null) it else completed(it, now) }
    fun clear(a: Attempt, now: Long): Attempt {
        val current = tick(a, now); val id = current.questions[current.index].id
        if (current.finishedAt != null || id in current.locked) return current
        val old = current.answers[id] ?: return current
        return current.copy(answers = current.answers + (id to Answer(hinted=old.hinted)))
    }
    fun retryQuiz(a: Attempt, id: String = newId(), assessments: List<AssessmentRevision> = emptyList()): Quiz = Quiz(
        id = id, subjectId = "retry", title = "Retry · ${a.title}".take(300), config = a.config,
        questions = AssessmentHistory.grades(a,assessments).let {grades->a.questions.filter {grades[it.id]?.let {g->!g.correct && !g.pending}==true}},
    )
}

object RevisionScheduler {
    const val DAY = 86_400_000L
    fun review(old: ReviewState, rating: Rating, now: Long): ReviewState {
        old.validate(); require(validTime(now))
        val ease = when (rating) { Rating.AGAIN -> old.easePermille - 200; Rating.HARD -> old.easePermille - 150; Rating.EASY -> old.easePermille + 150; Rating.GOOD -> old.easePermille }.coerceIn(1300, 3500)
        val interval = when (rating) {
            Rating.AGAIN -> 0
            Rating.HARD -> maxOf(1, (old.intervalDays * 1.2).toInt())
            Rating.GOOD -> when (old.repetitions) { 0 -> 1; 1 -> 3; else -> maxOf(old.intervalDays + 1, (old.intervalDays * ease / 1000.0).toInt()) }
            Rating.EASY -> maxOf(4, (old.intervalDays * ease / 1000.0 * 1.3).toInt())
        }.coerceAtMost(3650)
        val delay = if (rating == Rating.AGAIN) 10 * 60_000L else interval * DAY
        return old.copy(dueAt = minOf(MAX_EPOCH_MILLIS, now + delay), intervalDays = interval, easePermille = ease,
            repetitions = if (rating == Rating.AGAIN) 0 else old.repetitions.coerceAtMost(Int.MAX_VALUE - 1) + 1,
            lapses = if (rating == Rating.AGAIN) old.lapses.coerceAtMost(Int.MAX_VALUE - 1) + 1 else old.lapses, lastReviewedAt = now)
    }
    fun fromQuiz(old: ReviewState?, quizId: String, q: Question, correct: Boolean, now: Long): ReviewState {
        val base = old ?: ReviewState(q.id, quizId, now)
        return review(base, if (correct) Rating.GOOD else Rating.AGAIN, now)
    }
}
