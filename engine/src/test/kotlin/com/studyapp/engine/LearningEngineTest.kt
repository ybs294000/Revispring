package com.studyapp.engine

import org.junit.Test
import org.junit.Assert.*
import java.time.*

class LearningEngineTest {
    private val now = Instant.parse("2026-11-22T12:00:00Z").toEpochMilli()
    private val card = Flashcard("card", "What is ATP?", "Energy carrier", "Three letters")
    private val deck = Deck("deck", "subject", title = "Biology", cards = listOf(card))
    private val subject = Subject("subject", "Biology")
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) {} }
    @Test fun keywordMatchingUsesWordsPhrasesAndUnicodeNormalization() {
        val policy = KeywordPolicy(listOf("cell membrane"), listOf("ATP", "energy"), 60)
        val feedback = RecallGuidance.evaluate("The CELL, membrane uses ＡＴＰ.", policy)
        assertEquals(listOf("cell membrane", "ATP"), feedback.matched)
        assertTrue(feedback.meetsGuide)
        assertFalse(RecallGuidance.evaluate("cell membrane has cellular energy", KeywordPolicy(listOf("cell"), listOf("ATP"), 100)).meetsGuide)
        assertFalse(RecallGuidance.evaluate("cellular", KeywordPolicy(listOf("cell"))).meetsGuide)
        assertFalse(RecallGuidance.evaluate("Anything", KeywordPolicy()).available)
    }
    @Test fun requiredKeywordsAndThresholdAreIndependent() {
        val p = KeywordPolicy(listOf("required"), listOf("a", "b"), 30)
        assertFalse(RecallGuidance.evaluate("a b", p).meetsGuide)
        assertTrue(RecallGuidance.evaluate("required", p).meetsGuide)
        rejects { KeywordPolicy(listOf("ATP"), listOf("atp")).validate() }
        rejects { KeywordPolicy(listOf("!!!")).validate() }
    }
    @Test fun flashcardCsvRoundTripsMultilineUnicodeAndRejectsDuplicates() {
        val cards = listOf(card.copy(front = "What, exactly?\nनमस्ते", back = "A \"quoted\" answer"))
        assertEquals(cards, FlashcardCsv.decode(FlashcardCsv.encode(cards)))
        rejects { FlashcardCsv.decode(FlashcardCsv.encode(listOf(card, card))) }
    }
    @Test fun cardsAndCollectionsValidateBeforePersistence() {
        deck.validate()
        rejects { card.copy(back = "").validate() }
        rejects { deck.copy(cards = listOf(card, card)).validate() }
        rejects { Note(subjectId = "subject", title = "Note", markdown = "x".repeat(80_001)).validate() }
        rejects { RecallQuestion(prompt = "Q", answer = "").validate() }
    }
    @Test fun schedulesReuseQuizRevisionMath() {
        val old = LearningState("card", "deck", LearningKind.FLASHCARD, now)
        val next = LearningScheduler.rate(old, Rating.GOOD, now)
        assertEquals(now + RevisionScheduler.DAY, next.dueAt)
        val fail = LearningScheduler.rate(next, Rating.AGAIN, next.dueAt)
        assertEquals(next.dueAt + 600_000, fail.dueAt); assertEquals(1, fail.lapses)
    }
    @Test fun queueRespectsEachContentToggleAndSharedQuota() {
        val items = LearningCatalog.items(listOf(deck), emptyList(), emptyList())
        val state = LearningState("card", "deck", LearningKind.FLASHCARD, now)
        val event = LearningEvent(snapshot = items.single(), rating = Rating.GOOD, at = now, nextDueAt = now + 1000, scheduled = true)
        val quizLog = ReviewLog(questionId = "q", at = now, rating = Rating.GOOD, nextDueAt = now + 1000)
        val prefs = Preferences(dailyReviewLimit = 2)
        val queue = LearningPlanner.queue(listOf(subject), items, listOf(state), listOf(event), listOf(quizLog), prefs, now, ZoneId.of("UTC"))
        assertEquals(0, queue.remaining); assertEquals(2, queue.reviewedToday)
        assertTrue(LearningPlanner.queue(listOf(subject), items, listOf(state), emptyList(), emptyList(), prefs.copy(flashcardRevision = false), now, ZoneId.of("UTC")).due.isEmpty())
        assertTrue(LearningPlanner.queue(listOf(subject.copy(archived = true)), items, listOf(state), emptyList(), emptyList(), prefs, now, ZoneId.of("UTC")).due.isEmpty())
    }
    @Test fun practiceDoesNotConsumeScheduledReviewAllowance() {
        val item = LearningCatalog.items(listOf(deck), emptyList(), emptyList()).single()
        val event = LearningEvent(snapshot = item, rating = Rating.GOOD, at = now, nextDueAt = null, scheduled = false)
        event.validate()
        assertEquals(0, LearningPlanner.reviewedToday(listOf(event), now, ZoneId.of("UTC")))
    }
    @Test fun versionTwoRoundTripContainsEveryNewModel() {
        val item = LearningCatalog.items(listOf(deck), emptyList(), emptyList()).single()
        val p = StudyPack(subjects = listOf(subject), decks = listOf(deck), notes = listOf(Note("note", "subject", title = "Summary", markdown = "# A\nB")),
            qaBanks = listOf(QaBank("qa", "subject", title = "Recall", questions = listOf(RecallQuestion("prompt", "Q", "A")))),
            learningStates = listOf(LearningState("card", "deck", LearningKind.FLASHCARD, now)),
            learningEvents = listOf(LearningEvent(snapshot = item, rating = Rating.GOOD, at = now, nextDueAt = now + 1000, scheduled = true)),
            sessions = listOf(SessionEngine.finish(StudySession(startedAt = now), now + 1000)), plans = listOf(DailyPlan("2026-11-23", listOf(PlanTask(title = "Review")))))
        assertEquals(p, Portability.decode(Portability.encode(p)))
        rejects { Portability.validate(p.copy(version = 1)) }
    }
    @Test fun legacyVersionOneImportsUpgradeWithoutLosingQuizData() {
        val text = """{"format":"studyapp","version":1,"subjects":[{"id":"subject","name":"Biology"}]}"""
        val p = Portability.decode(text)
        assertEquals(3, p.version); assertEquals(listOf(subject), p.subjects); assertTrue(p.decks.isEmpty())
    }
    @Test fun orphanAndDuplicateLearningRecordsRejectEntirePack() {
        val p = StudyPack(subjects = listOf(subject), decks = listOf(deck))
        rejects { Portability.validate(p.copy(learningStates = listOf(LearningState("gone", "deck", LearningKind.FLASHCARD, now)))) }
        rejects { Portability.validate(p.copy(qaBanks = listOf(QaBank("qa", "subject", title = "Q", questions = listOf(RecallQuestion("card", "Q", "A")))))) }
        rejects { Portability.validate(p.copy(sessions = listOf(StudySession(startedAt = now), StudySession(startedAt = now)))) }
    }
    @Test fun nativeMarkdownPreservesCodeAndNeverExecutesHtml() {
        val blocks = MarkdownNotes.blocks("# Title\n\n- One\n- Two\n\n```kotlin\nprintln(1)\n```\n\n<script>alert(1)</script>")
        assertEquals(MarkdownKind.HEADING, blocks.first().kind)
        assertEquals(2, blocks.count { it.kind == MarkdownKind.BULLET })
        assertEquals("println(1)", blocks.first { it.kind == MarkdownKind.CODE }.text)
        assertTrue(blocks.last().text.contains("<script>"))
    }
    @Test fun generatedSheetsAreBoundedAndReportTruncation() {
        val draft = RevisionSheets.build("Review", listOf(SheetSource("n", "N", "x".repeat(500))), 200)
        assertTrue(draft.truncated); assertTrue(draft.markdown.length <= 200); assertEquals(listOf("n"), draft.sourceIds)
        val exact = RevisionSheets.build("Review", listOf(SheetSource("n", "N", "Small")))
        assertFalse(exact.truncated); assertTrue(exact.markdown.contains("Small"))
    }
    @Test fun sessionPauseResumeAndDeadlineSurviveSerialization() {
        var session = StudySession(startedAt = now, targetMinutes = 1)
        session = SessionEngine.pause(session, now + 20_000)
        assertEquals(20_000L, SessionEngine.elapsed(session, now + 200_000))
        session = SessionEngine.resume(session, now + 200_000)
        val encoded = Portability.json.encodeToString(StudySession.serializer(), session)
        val restored = Portability.json.decodeFromString<StudySession>(encoded)
        val done = SessionEngine.tick(restored, now + 300_000)
        assertEquals(now + 240_000, done.finishedAt); assertEquals(60_000L, SessionEngine.elapsed(done, now + 500_000)); done.validate()
        assertEquals(done, SessionEngine.finish(done, now + 900_000))
    }
    @Test fun focusTotalsSplitAtMidnightAndExcludePausesAndBreaks() {
        val zone = ZoneId.of("Asia/Kolkata")
        val start = ZonedDateTime.of(2026,11,22,23,50,0,0,zone).toInstant().toEpochMilli()
        var s = StudySession(startedAt = start, targetMinutes = 0)
        s = SessionEngine.pause(s, start + 20 * 60_000)
        s = SessionEngine.resume(s, start + 40 * 60_000)
        s = SessionEngine.finish(s, start + 50 * 60_000)
        val b = s.copy(id = "break", kind = SessionKind.BREAK)
        assertEquals(10 * 60_000L, SessionEngine.focusMillisOn(listOf(s,b), LocalDate.of(2026,11,22), zone, start + 60 * 60_000))
        assertEquals(20 * 60_000L, SessionEngine.focusMillisOn(listOf(s,b), LocalDate.of(2026,11,23), zone, start + 60 * 60_000))
    }
    @Test fun dstDayUsesRealIntervalsRatherThanAssumingTwentyFourHours() {
        val zone = ZoneId.of("America/New_York"); val day = LocalDate.of(2026,11,1)
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli(); val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val s = SessionEngine.finish(StudySession(startedAt = start, targetMinutes = 0), end)
        assertEquals(25 * 60 * 60_000L, SessionEngine.focusMillisOn(listOf(s), day, zone, end))
    }
    @Test fun overlappingImportedSessionsDoNotDoubleCountFocusTime() {
        val day = Instant.ofEpochMilli(now).atZone(ZoneId.of("UTC")).toLocalDate()
        val a = SessionEngine.finish(StudySession(startedAt = now, targetMinutes = 0), now + 10000)
        val b = SessionEngine.finish(StudySession(startedAt = now + 5000, targetMinutes = 0), now + 15000)
        assertEquals(15000L, SessionEngine.focusMillisOn(listOf(a,b), day, ZoneId.of("UTC"), now + 20000))
    }
    @Test fun planningRemindersRemainIndependentOfRevisionToggle() {
        val p = Preferences(reminders = true, revisionEnabled = false)
        assertTrue(ReminderPolicy.shouldNotify(p, 19, 0, true, 2))
        assertFalse(ReminderPolicy.shouldNotify(p.copy(planningReminders = false), 19, 0, true, 2))
        assertFalse(ReminderPolicy.shouldNotify(p, 23, 0, true, 2))
    }
    @Test fun indicKeywordMatchingPreservesCombiningVowelMarks() {
        assertTrue(RecallGuidance.evaluate("ऊर्जा की आवश्यकता है", KeywordPolicy(listOf("ऊर्जा"))).meetsGuide)
        assertFalse(RecallGuidance.evaluate("उर्जा", KeywordPolicy(listOf("ऊर्जा"))).meetsGuide)
    }
    @Test fun sessionValidationRejectsOverlappingIntervalsAndInvalidReflections() {
        rejects { StudySession(startedAt = 0, spans = listOf(SessionSpan(0,20), SessionSpan(10,30)), runningSince = null).validate() }
        rejects { StudySession(startedAt = 0, reflection = Reflection()).validate() }
        rejects { Reflection(feeling = 6).validate() }
        val paused = SessionEngine.pause(StudySession(startedAt = now), now + 1000)
        rejects { SessionEngine.resume(paused, now) }
    }
    @Test fun nextDaySuggestionsCarryIncompleteTasksAndRespectBudget() {
        val previous = DailyPlan("2026-11-22", listOf(PlanTask(title = "Finish reading", minutes = 20), PlanTask(title = "Done", done = true)))
        val suggestion = PlanningEngine.suggestions(LocalDate.of(2026,11,23), ZoneId.of("UTC"), listOf(subject), emptyList(), emptyList(), LearningCatalog.items(listOf(deck), emptyList(), emptyList()), listOf(LearningState("card","deck",LearningKind.FLASHCARD,now)), previous, 25)
        assertEquals("Finish reading", suggestion.first().title); assertEquals(25, suggestion.sumOf { it.minutes }); assertEquals(2, suggestion.size)
        rejects { DailyPlan("2026-02-30").validate() }
    }
}
