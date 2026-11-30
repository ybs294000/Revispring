package com.studyapp.engine

import java.security.MessageDigest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable

data class DuplicationPlan(val source:ContentRef,val created:ContentRef,val content:StudyPack,val warnings:List<String>)

/** Fresh authored definitions only. Native adapters create new schedules, never copy history. */
object ContentDuplication {
    fun contains(pack:StudyPack,ref:ContentRef):Boolean=when(ref.kind){ContentKind.QUIZ->pack.quizzes.any {it.id==ref.id};ContentKind.DECK->pack.decks.any {it.id==ref.id};ContentKind.NOTE->pack.notes.any {it.id==ref.id};ContentKind.QA_BANK->pack.qaBanks.any {it.id==ref.id};else->false}
    fun version(pack:StudyPack,source:ContentRef):String {
        source.validate()
        val encoded=when(source.kind){
            ContentKind.QUIZ->Portability.json.encodeToString(requireNotNull(pack.quizzes.find {it.id==source.id}){"Quiz unavailable"})
            ContentKind.DECK->Portability.json.encodeToString(requireNotNull(pack.decks.find {it.id==source.id}){"Deck unavailable"})
            ContentKind.NOTE->Portability.json.encodeToString(requireNotNull(pack.notes.find {it.id==source.id}){"Note unavailable"})
            ContentKind.QA_BANK->Portability.json.encodeToString(requireNotNull(pack.qaBanks.find {it.id==source.id}){"Q&A bank unavailable"})
            else->throw IllegalArgumentException("Choose a quiz, deck, note/sheet or Q&A bank to duplicate")
        }
        return MessageDigest.getInstance("SHA-256").digest(encoded.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    }
    fun prepare(pack:StudyPack,source:ContentRef,title:String,expectedVersion:String,now:Long,nextId:()->String=::newId):DuplicationPlan {
        Portability.validate(pack);require(validTime(now));val name=title.trim()
        require(name.isNotEmpty() && name.length<=300){"Use a title of 1–300 characters"}
        require(validMediaId(expectedVersion) && version(pack,source)==expectedVersion){"This content changed. Reopen the duplicate dialog."}
        val allQuestions=pack.quizzes.flatMap {it.questions}+pack.attempts.flatMap {it.questions}
        val claimed=(ContentCatalog.refs(pack).map {it.id}+pack.attempts.flatMap {listOf(it.id,it.quizId)}+allQuestions.flatMap {q->listOf(q.id)+q.options.map {it.id}+q.blanks.map {it.id}+q.matching?.let {m->m.left.map {it.id}+m.right.map {it.id}}.orEmpty()+listOfNotNull(q.context?.id)}+pack.decks.flatMap {it.cards}.mapNotNull {it.native?.groupId}+pack.learningEvents.flatMap {listOf(it.id,it.snapshot.itemId,it.snapshot.sourceId)}+pack.reviewLogs.map {it.questionId}).toMutableSet()
        val knowledge=pack.workspace.knowledge
        claimed+=(knowledge.tags.map {it.ref}+knowledge.favourites+knowledge.pins+knowledge.recent.map {it.ref}+knowledge.relations.flatMap {listOf(it.from,it.to)}).map {it.id}
        claimed+=knowledge.relations.map {it.id}
        claimed+=pack.workspace.copies.flatMap {listOf(it.id,it.source.id,it.created.id)}
        claimed+=pack.workspace.trash.flatMap {snapshot->snapshot.content.refs().map {it.id}+snapshot.removed.map {it.id}+snapshot.id+snapshot.content.decks.flatMap {it.cards}.mapNotNull {it.native?.groupId}}
        fun allocate()=nextId().also {require(validId(it) && claimed.add(it)){"Generated identifier is already used. Retry duplication."}}
        val created=ContentRef(source.kind,allocate());val mapping=linkedMapOf(source to created)
        fun mapped(kind:ContentKind,id:String):String=allocate().also {mapping[ContentRef(kind,id)]=ContentRef(kind,it)}
        val contexts=mutableMapOf<String,String>();val groups=mutableMapOf<String,String>()
        val warnings=mutableListOf("Copies have independent content IDs and no copied attempts, ratings, schedules or personal shortcuts. Embedded note/document links keep their original targets.","Direct tags and relationships within the collection are copied. Manual relationships to other collections are not duplicated.")
        var result=when(source.kind){
            ContentKind.QUIZ->{val q=pack.quizzes.single {it.id==source.id}
                val questions=q.questions.map {v->
                    val options=v.options.associate {it.id to allocate()}
                    val matching=v.matching?.let {m->
                        val left=m.left.associate {it.id to allocate()};val right=m.right.associate {it.id to allocate()}
                        m.copy(left=m.left.map {it.copy(id=left.getValue(it.id))},right=m.right.map {it.copy(id=right.getValue(it.id))},correct=m.correct.map {left.getValue(it.key) to right.getValue(it.value)}.toMap())
                    }
                    v.copy(id=mapped(ContentKind.QUESTION,v.id),options=v.options.map {it.copy(id=options.getValue(it.id))},correctIds=v.correctIds.map {options.getValue(it)}.toSet(),correctOrder=v.correctOrder.map {options.getValue(it)},blanks=v.blanks.map {it.copy(id=allocate())},matching=matching,context=v.context?.let {it.copy(id=contexts.getOrPut(it.id){allocate()})})
                }
                StudyPack(quizzes=listOf(q.copy(id=created.id,title=name,questions=questions)))
            }
            ContentKind.DECK->{val d=pack.decks.single {it.id==source.id}
                val cards=d.cards.map {c->
                    val native=c.native?.let {it.copy(groupId=groups.getOrPut(it.groupId){allocate()})}
                    val id=if(native==null)allocate() else NativeCards.id(native.groupId,native.variant).also {if(native.variant!=1)require(claimed.add(it)){"Generated variant identifier is already used"}}
                    mapping[ContentRef(ContentKind.CARD,c.id)]=ContentRef(ContentKind.CARD,id)
                    c.copy(id=id,ankiOrigin=null,native=native)
                }
                if(d.ankiArchiveId!=null || d.cards.any {it.ankiOrigin!=null})warnings+="Imported Anki cards are duplicated as rendered native cards, without original Anki fields/templates/provenance. The original deck stays unchanged."
                StudyPack(decks=listOf(d.copy(id=created.id,title=name,cards=cards,ankiArchiveId=null)))
            }
            ContentKind.NOTE->{val n=pack.notes.single {it.id==source.id};StudyPack(notes=listOf(n.copy(id=created.id,title=name,updatedAt=now)))}
            ContentKind.QA_BANK->{val b=pack.qaBanks.single {it.id==source.id};StudyPack(qaBanks=listOf(b.copy(id=created.id,title=name,questions=b.questions.map {it.copy(id=mapped(ContentKind.QA_PROMPT,it.id))})))}
            else->error("Unsupported duplication source")
        }
        val subjectId=(result.quizzes.map {it.subjectId}+result.decks.map {it.subjectId}+result.notes.map {it.subjectId}+result.qaBanks.map {it.subjectId}).single()
        val unit=(result.quizzes.map {it.chapterId}+result.decks.map {it.chapterId}+result.notes.map {it.chapterId}+result.qaBanks.map {it.chapterId}).single()
        val originals=CardTags.index(pack);val overrides=pack.workspace.knowledge.tags.associate {it.ref to it.tags}
        val tags=mapping.mapNotNull {(old,next)->val own=overrides[old] ?: originals[old].orEmpty();if(old.kind!=ContentKind.NOTE && own.isNotEmpty())ContentTags(next,own) else null}
        val relations=pack.workspace.knowledge.relations.mapNotNull {v->val from=mapping[v.from];val to=mapping[v.to];if(from==null || to==null)null else v.copy(id=allocate(),from=from,to=to).normalized()}
        val assets=AudioCards.cues(result).values.map {it.assetId}.toSet()
        result=result.copy(subjects=pack.subjects.filter {it.id==subjectId},chapters=pack.chapters.filter {it.id==unit},workspace=StudyWorkspace(attachments=pack.workspace.attachments.filter {it.id in assets},knowledge=KnowledgeState(tags=tags,relations=relations)))
        Portability.encode(result)
        return DuplicationPlan(source,created,result,warnings)
    }
}

/** Bounded private operation evidence, separate from immutable study/assessment history. */
@Serializable data class DuplicationReceipt(val id:String,val source:ContentRef,val sourceVersion:String,val title:String,val created:ContentRef,val at:Long) {
    fun validate(){
        source.validate();created.validate()
        require(validId(id) && created.id==id && source!=created && source.kind==created.kind && source.kind in setOf(ContentKind.QUIZ,ContentKind.DECK,ContentKind.NOTE,ContentKind.QA_BANK))
        require(validMediaId(sourceVersion) && title==title.trim() && title.isNotEmpty() && title.length<=300 && validTime(at))
    }
    fun matches(ref:ContentRef,name:String,version:String)=source==ref && title==name.trim() && sourceVersion==version
}
object DuplicationReceipts {
    fun merge(left:List<DuplicationReceipt>,right:List<DuplicationReceipt>):List<DuplicationReceipt> {
        val combined=left.associateBy {it.id}.toMutableMap()
        right.forEach {it.validate();require(combined[it.id]==null || combined[it.id]==it){"Conflicting copy operation receipt"};combined[it.id]=it}
        return combined.values.toList().takeLast(1000)
    }
    fun record(old:List<DuplicationReceipt>,receipt:DuplicationReceipt)=merge(old,listOf(receipt))
}
