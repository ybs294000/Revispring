package com.studyapp.engine

data class StudyPrintRequest(val collectionId: String, val first: Int = 1, val last: Int = 1, val answers: Boolean = false, val hints: Boolean = false)
data class StudyPrintContent(val title: String, val markdown: String, val warnings: List<String>)

/** A print is an immutable worksheet, never an attempt or a portable backup. */
object StudyPrinting {
    fun documentName(title: String): String = title.map {if(it.code<32 || it.code==127 || it in "/\\:*?\"<>|")' ' else it}.joinToString("").trim().take(120).ifBlank {"Study worksheet"}
    fun prepare(pack: StudyPack, request: StudyPrintRequest): StudyPrintContent {
        val note=pack.notes.find {it.id==request.collectionId}
        val deck=pack.decks.find {it.id==request.collectionId}
        val bank=pack.qaBanks.find {it.id==request.collectionId}
        val quiz=pack.quizzes.find {it.id==request.collectionId}
        require(listOfNotNull(note,deck,bank,quiz).size==1) {"This study collection is unavailable"}
        val count=note?.let {1} ?: deck?.cards?.size ?: bank?.questions?.size ?: quiz!!.questions.size
        require(request.first>=1 && request.last in request.first..count && request.last-request.first<100) {"Choose a valid range of at most 100 items"}
        val title=note?.title ?: deck?.title ?: bank?.title ?: quiz!!.title
        val warnings=mutableListOf("Paper exports do not contain interactive links, schedules or history. Keep a native bundle for backup.")
        val out=StringBuilder("<h1>${escape(title)}</h1>\n\n")
        fun add(text: String) {require(out.length.toLong()+text.length<=200000) {"This worksheet is too long. Choose fewer items."};out.append(text)}
        fun heading(label: String)=add("\n\n## $label\n\n")
        when {
            note!=null -> {note.validate();add(note.markdown)}
            deck!=null -> {
                deck.cards.subList(request.first-1,request.last).forEachIndexed {i,c->
                    c.validate();heading("Card ${request.first+i}");add(c.front)
                    if(request.hints && c.hint.isNotBlank()){heading("Hint");add(c.hint)}
                    if(request.answers){heading("Answer");add(c.back)}
                    if(c.frontAudio!=null || (request.answers && c.backAudio!=null)) {
                        if(warnings.none {it.startsWith("Audio")})warnings.add("Audio is not embedded in a printed worksheet. Listen to the original in the app.")
                        c.frontAudio?.let {add("\n\nAudio prompt: ${escape(it.label)}")}
                        if(request.answers)c.backAudio?.let {add("\n\nAnswer audio: ${escape(it.label)}")}
                    }
                }
            }
            bank!=null -> bank.questions.subList(request.first-1,request.last).forEachIndexed {i,q->
                q.validate();heading("Prompt ${request.first+i}");add(q.prompt)
                if(request.answers){heading("Model answer");add(q.answer)}
            }
            quiz!=null -> quiz.questions.subList(request.first-1,request.last).forEachIndexed {i,q->
                q.validate();heading("Question ${request.first+i} · ${q.type.label}")
                q.context?.let {add("<h3>${escape(it.title)}</h3>\n\n${it.text}\n\n")};add(q.prompt)
                if(q.options.isNotEmpty())q.options.forEachIndexed {index,option->add("\n\n${index+1}. ${option.text}")}
                q.matching?.let {spec->
                    heading("Match each left item to a right item")
                    spec.left.forEachIndexed {index,option->add("\n\nLeft ${index+1}: ${option.text}")}
                    spec.right.forEachIndexed {index,option->add("\n\nRight ${index+1}: ${option.text}")}
                }
                q.blanks.forEach {add("\n\n${escape(it.label)}: ____________________")}
                q.descriptive?.let {add("\n\nResponse guidance: ${it.minimumWords}–${it.maximumWords} words. Written responses require self-assessment.")}
                if(request.hints && q.hint.isNotBlank()){heading("Hint");add(q.hint)}
                if(request.answers){heading(if(q.type==QuestionType.DESCRIPTIVE)"Model answer (self-assessed)" else "Answer");add(QuestionText.correct(q));if(q.explanation.isNotBlank()){heading("Explanation");add(q.explanation)};q.descriptive?.rubric?.forEach {add("\n\n• $it")}}
            }
        }
        return StudyPrintContent(title,out.toString(),warnings)
    }
    fun format(content: StudyPrintContent, token: String): FormattedRichDocument {
        require(content.markdown.length<=200000 && content.title.length<=300 && content.warnings.size<=20)
        val formatted=RichDocument.format(content.markdown,RichDocumentStyle(fontSize=14f),token)
        val document=org.jsoup.Jsoup.parse(formatted.html)
        document.select("a").unwrap()
        document.title(content.title)
        document.head().appendElement("style").text("@page{margin:14mm} @media print{html,body{background:#fff;color:#202124}h1,h2,h3{break-after:avoid}img{max-height:240mm;object-fit:contain}pre,.katex-display{overflow:visible}table{display:table;overflow:visible}thead{display:table-header-group}tr{break-inside:avoid}}")
        content.warnings.forEach {document.body().appendElement("p").text(it)}
        return FormattedRichDocument(document.outerHtml(),formatted.images)
    }
    private fun escape(text: String)=text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
}
