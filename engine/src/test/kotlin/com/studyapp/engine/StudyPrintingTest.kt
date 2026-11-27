package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class StudyPrintingTest {
    @Test fun printDocumentNamesCannotSupplyPathsOrControlCharacters() {
        assertEquals("Cell   chapter",StudyPrinting.documentName(" Cell / chapter\n"))
        assertEquals("Study worksheet",StudyPrinting.documentName("\u0000/\\:*?\"<>|"))
        assertEquals(120,StudyPrinting.documentName("x".repeat(300)).length)
    }
    @Test fun worksheetNeverLeaksHiddenAnswersHintsOrOtherItems() {
        val quiz=Quiz("q","s",title="Practice",questions=listOf(
            Question("one","First",options=listOf(Option("a","Visible option"),Option("b","Other")),correctIds=setOf("a"),explanation="SECRET EXPLANATION",hint="SECRET HINT"),
            Question("two","Secret question",type=QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("SECRET MODEL"))))
        val pack=StudyPack(quizzes=listOf(quiz))
        val plain=StudyPrinting.prepare(pack,StudyPrintRequest("q",1,1))
        assertTrue(plain.markdown.contains("Visible option"));assertFalse(plain.markdown.contains("SECRET"));assertFalse(plain.markdown.contains("Secret question"))
        val key=StudyPrinting.prepare(pack,StudyPrintRequest("q",1,2,true,true));assertTrue(key.markdown.contains("SECRET MODEL"));assertTrue(key.markdown.contains("SECRET EXPLANATION"));assertTrue(key.markdown.contains("SECRET HINT"));assertTrue(key.markdown.contains("self-assessed"))
    }
    @Test fun rangesAndTextAreBoundedWithoutSilentlyDroppingItems() {
        val deck=Deck("d","s",title="Deck",cards=(1..101).map {Flashcard("c$it","Front $it","Answer $it")})
        val pack=StudyPack(decks=listOf(deck))
        for(r in listOf(StudyPrintRequest("d",0,1),StudyPrintRequest("d",1,101),StudyPrintRequest("d",2,1),StudyPrintRequest("missing")))assertThrows(IllegalArgumentException::class.java){StudyPrinting.prepare(pack,r)}
        val tail=StudyPrinting.prepare(pack,StudyPrintRequest("d",100,101,true));assertTrue(tail.markdown.contains("Answer 101"));assertFalse(tail.markdown.contains("Front 99"))
        val huge=deck.copy(cards=(1..100).map {Flashcard("c$it","x".repeat(20000),"y")})
        assertThrows(IllegalArgumentException::class.java){StudyPrinting.prepare(pack.copy(decks=listOf(huge)),StudyPrintRequest("d",1,100))}
    }
    @Test fun noteAndCardMediaMathAndMetadataArePreservedOnlyForPrintedFaces() {
        val image="a".repeat(64);val back="b".repeat(64)
        val card=Flashcard("c","Front \\(x^2\\)\n\n![Figure](media:$image)","![Secret](media:$back)",frontAudio=CardAudio("c".repeat(64),0,1000,"Recall recording"))
        val pack=StudyPack(decks=listOf(Deck("d","s",title="Deck <script>",cards=listOf(card))))
        val worksheet=StudyPrinting.prepare(pack,StudyPrintRequest("d"));assertEquals(setOf(image),RichText.mediaIds(worksheet.markdown));assertTrue(worksheet.markdown.contains("\\(x^2\\)"));assertTrue(worksheet.warnings.any {it.startsWith("Audio")});assertTrue(worksheet.markdown.contains("&lt;script&gt;"))
        val note=Note("n","s",title="Sheet",markdown="![Figure](media:$image)",sheet=true)
        assertEquals(setOf(image),RichText.mediaIds(StudyPrinting.prepare(StudyPack(notes=listOf(note)),StudyPrintRequest("n")).markdown))
    }
    @Test fun printHtmlKeepsTheOfflineAllowlistAndUnwrapsInteractiveLinks() {
        val content=StudyPrintContent("Worksheet","[Note](note:note) [PDF](document:doc?page=1) <script>alert(1)</script> \\(x^2\\)",listOf("No audio"))
        val html=StudyPrinting.format(content,"print-test").html
        assertFalse(html.contains("href=\"note:"));assertFalse(html.contains("href=\"document:"));assertFalse(html.contains("alert(1)"))
        assertTrue(html.contains("data-tex=\"x^2\""));assertTrue(html.contains("connect-src 'none'"));assertTrue(html.contains("@media print"));assertTrue(html.contains("No audio"))
    }
    @Test fun allAssessmentAnswersUseTheirOwnDefinitionsAndDoNotMutateHistory() {
        val questions=listOf(
            Question("n","Number",QuestionType.NUMERICAL,numerical=NumericalSpec("42")),
            Question("b","Blank",QuestionType.FILL_BLANKS,blanks=listOf(TextBlank("blank","Term",listOf("mitosis")))),
            Question("m","Match",QuestionType.MATCHING,matching=MatchingSpec(listOf(Option("l1","L1"),Option("l2","L2")),listOf(Option("r1","R1"),Option("r2","R2")),mapOf("l1" to "r2","l2" to "r1"))),
            Question("o","Order",QuestionType.ORDERING,options=listOf(Option("a","Alpha"),Option("b","Beta")),correctOrder=listOf("b","a")))
        val pack=StudyPack(quizzes=listOf(Quiz("q","s",title="Mixed",questions=questions)))
        val worksheet=StudyPrinting.prepare(pack,StudyPrintRequest("q",1,4));assertFalse(worksheet.markdown.contains("42"));assertFalse(worksheet.markdown.contains("mitosis"));assertFalse(worksheet.markdown.contains("L1 → R2"))
        val key=StudyPrinting.prepare(pack,StudyPrintRequest("q",1,4,true));for(answer in listOf("42","mitosis","L1 → R2","1. Beta"))assertTrue(answer,key.markdown.contains(answer))
        assertTrue(pack.attempts.isEmpty())
    }
}
