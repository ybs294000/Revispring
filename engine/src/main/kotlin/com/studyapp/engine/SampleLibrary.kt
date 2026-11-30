package com.studyapp.engine

/** Explicitly added synthetic examples; never mixed with a user's real study history. */
object SampleLibrary {
    fun create(now:Long):StudyPack {
        require(validTime(now))
        val subject=Subject(name="Explore Revispring")
        val unit=Chapter(subjectId=subject.id,name="Try the study tools")
        val guideId=newId();val recallId=newId()
        val questions=listOf(
            Question(prompt="Which action tests what you can recall?",options=listOf(Option("recall","Answer before revealing"),Option("read","Only reread the answer")),correctIds=setOf("recall"),hint="Try retrieving the answer first.",explanation="Answering before revealing makes gaps in recall visible."),
            Question(prompt="Which study tools can work offline?",type=QuestionType.MULTIPLE,options=listOf(Option("notes","Imported notes"),Option("quiz","Saved quizzes"),Option("online","A new request to an online AI provider")),correctIds=setOf("notes","quiz"),explanation="Ordinary study works offline. Optional provider requests require internet and your own key."),
            Question(prompt="A backup ZIP can include original images, audio and PDFs.",type=QuestionType.TRUE_FALSE,options=listOf(Option("true","True"),Option("false","False")),correctIds=setOf("true")),
            Question(prompt="A session lasts 15 minutes. How many seconds is that?",type=QuestionType.NUMERICAL,numerical=NumericalSpec("900"),explanation="15 × 60 = 900 seconds."),
            Question(prompt="Complete: retrieve an answer before you ___ it.",type=QuestionType.FILL_BLANKS,blanks=listOf(TextBlank(label="Missing word",accepted=listOf("reveal","view","read")))),
            Question(prompt="Match each tool to its purpose.",type=QuestionType.MATCHING,matching=MatchingSpec(listOf(Option("note","Note"),Option("card","Flashcard")),listOf(Option("reference","Read a reference"),Option("prompt","Recall a prompt")),mapOf("note" to "reference","card" to "prompt"))),
            Question(prompt="Put a recall session in order.",type=QuestionType.ORDERING,options=listOf(Option("try","Try to answer"),Option("reveal","Reveal and compare"),Option("rate","Rate your recall")),correctOrder=listOf("try","reveal","rate")),
            Question(prompt="Explain a study routine you could follow tomorrow.",type=QuestionType.DESCRIPTIVE,descriptive=DescriptiveSpec("Choose a small topic, try to recall it, check the material and plan another review.",listOf("A specific topic","An attempt before revealing","A follow-up review")),context=QuestionContext(title="A practical study plan",text="You have twenty minutes available tomorrow. Choose a manageable topic and decide how to check your understanding.",kind=QuestionContextKind.CASE_STUDY)),
        )
        val quiz=Quiz(subjectId=subject.id,chapterId=unit.id,title="Try every question type",description="Practice examples only. Written responses are self-assessed; they are not objective correctness.",questions=questions,config=QuizConfig(shuffleQuestions=false,shuffleOptions=false))
        val sources=listOf(
            NativeCardSource(newId(),NativeCardMode.BASIC,"What should you do before revealing an answer?","Try to recall it."),
            NativeCardSource(newId(),NativeCardMode.REVERSED,"Retrieval practice","Try to recall information before checking it."),
            NativeCardSource(newId(),NativeCardMode.CLOZE,"A useful routine is {{c1::recall}}, {{c2::check}} and review.","Use the reveal step to compare with your own attempt."),
            NativeCardSource(newId(),NativeCardMode.TEMPLATE,"A small daily plan","Choose one topic and one practice task.",template=CardTemplate("**Prompt:** {{front}}","{{back}}\n\n*One small step is enough to begin.*")),
            NativeCardSource(newId(),NativeCardMode.BASIC,"Type the word: recall","Recall",typed=TypedRecall(listOf("recall"))),
        )
        val deck=Deck(subjectId=subject.id,chapterId=unit.id,title="Try flashcards",cards=sources.flatMap(NativeCards::generate))
        val notes=listOf(
            Note(guideId,subject.id,unit.id,"Start here","# Your offline study workspace\n\nThese examples are safe to edit or delete. They are not your own learning evidence.\n\n- Organize material into subjects and chapters.\n- Try a quiz or a flashcard session.\n- Import Markdown notes, image bundles, Anki packages, audio or PDFs.\n- Use **Focus reading** for a quieter page.\n- Back up with a portable ZIP before uninstalling or moving devices.\n\n[Read the recall example](note:$recallId)\n\n## A small formula\n\nA quarter is \\(\\frac{1}{4}\\). Mathematics renders offline.\n\nPermissions are optional. Enable notifications only if you want reminders. AI is optional and sends only the context you explicitly review.",updatedAt=now,tags=listOf("sample","getting-started")),
            Note(recallId,subject.id,unit.id,"Recall example","# Check your understanding\n\nClose this page and explain one idea from memory. Reopen it and check what was missing.\n\n[Return to the guide](note:$guideId)",updatedAt=now,tags=listOf("sample")),
            Note(subjectId=subject.id,chapterId=unit.id,title="A quick revision sheet",markdown="# Before your next session\n\n1. Choose a small topic.\n2. Recall without looking.\n3. Check and correct.\n4. Plan a follow-up review.",sheet=true,tags=listOf("sample"),updatedAt=now),
        )
        val bank=QaBank(subjectId=subject.id,chapterId=unit.id,title="Try written recall",questions=listOf(RecallQuestion(prompt="Why reveal the model answer after your own attempt?",answer="Trying to recall first makes missing or confused ideas easier to notice when you compare your answer.",keywords=KeywordPolicy(supporting=listOf("recall","compare","missing"),threshold=50))))
        return StudyPack(subjects=listOf(subject),chapters=listOf(unit),quizzes=listOf(quiz),decks=listOf(deck),notes=notes,qaBanks=listOf(bank)).also(Portability::validate)
    }
}
