package com.studyapp.engine

import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable enum class ContentKind(val label:String) {
    SUBJECT("Subject"),UNIT("Chapter"),QUIZ("Quiz"),QUESTION("Question"),DECK("Flashcard deck"),CARD("Flashcard"),NOTE("Note / sheet"),QA_BANK("Q&A bank"),QA_PROMPT("Recall prompt"),DOCUMENT("PDF document"),AUDIO("Audio note"),PLAYLIST("Audio playlist"),EXAM("Examination")
}
@Serializable data class ContentRef(val kind:ContentKind,val id:String) {
    val key:String get()="${kind.name}:$id"
    fun validate(){require(validId(id)){"Invalid content reference"}}
}
@Serializable data class ContentTags(val ref:ContentRef,val tags:List<String>)
@Serializable data class RecentContent(val ref:ContentRef,val at:Long)
@Serializable enum class RelationKind(val label:String){RELATED("Related"),BUILDS_ON("Builds on"),EXAMPLE_OF("Example of")}
@Serializable data class ContentRelation(val id:String=newId(),val from:ContentRef,val to:ContentRef,val kind:RelationKind=RelationKind.RELATED,val label:String="") {
    fun normalized():ContentRelation=if(kind==RelationKind.RELATED && from.key>to.key)copy(from=to,to=from) else this
    fun validate(){require(validId(id) && from!=to && label.length<=100);from.validate();to.validate();require(this==normalized()){ "Store related pairs in canonical order" }}
}
@Serializable data class KnowledgeState(
    val tags:List<ContentTags> = emptyList(),val favourites:Set<ContentRef> = emptySet(),
    val pins:List<ContentRef> = emptyList(),val recent:List<RecentContent> = emptyList(),val relations:List<ContentRelation> = emptyList(),
) {
    /** Sharing carries authored tags/links; personal shortcuts and recency never travel. */
    fun shared(refs:Set<ContentRef>)=KnowledgeState(tags=tags.filter {it.ref in refs},relations=relations.filter {it.from in refs && it.to in refs}).also {it.validate()}
    fun validate(){
        require(tags.size<=10000 && tags.map {it.ref}.distinct().size==tags.size)
        tags.forEach {it.ref.validate();require(it.ref.kind!=ContentKind.NOTE){"Note tags belong to the note definition"};if(it.ref.kind==ContentKind.CARD)CardTags.validate(it.tags) else KnowledgeTags.validate(it.tags)}
        require(favourites.size<=5000 && pins.size<=50 && pins.distinct().size==pins.size && recent.size<=100 && recent.map {it.ref}.distinct().size==recent.size)
        (favourites+pins+recent.map {it.ref}).forEach(ContentRef::validate);recent.forEach {require(validTime(it.at))}
        require(relations.size<=5000 && relations.map {it.id}.distinct().size==relations.size && relations.map {Triple(it.from,it.to,it.kind)}.distinct().size==relations.size)
        relations.forEach(ContentRelation::validate)
    }
    fun merge(other:KnowledgeState):KnowledgeState {
        validate();other.validate()
        fun <T,K> combine(a:List<T>,b:List<T>,key:(T)->K):List<T>{val result=a.associateBy(key).toMutableMap();b.forEach {require(result[key(it)]==null || result[key(it)]==it){"Conflicting knowledge metadata"};result[key(it)]=it};return result.values.toList()}
        val recent=if(recent.isEmpty())other.recent else if(other.recent.isEmpty() || recent==other.recent)recent else (recent+other.recent).groupBy {it.ref}.values.map {it.maxBy {r->r.at}}.sortedWith(compareByDescending<RecentContent>{it.at}.thenBy {it.ref.key}).take(100)
        return KnowledgeState(combine(tags,other.tags){it.ref},favourites+other.favourites,(pins+other.pins).distinct(),recent,combine(relations,other.relations){it.id}).also {it.validate()}
    }
}
object KnowledgeTags {
    fun normalize(text:String):String=Normalizer.normalize(text,Normalizer.Form.NFKC).lowercase(Locale.ROOT).trim()
    fun clean(tags:List<String>):List<String> = tags.map(String::trim).filter(String::isNotEmpty).distinctBy(::normalize)
    fun validate(tags:List<String>){require(tags.size<=30 && tags==clean(tags) && tags.all {it.length<=50 && it.none {c->c.code<32}}){"Use at most 30 distinct tags, each up to 50 characters"}}
}
object ContentCatalog {
    fun refs(pack:StudyPack):Set<ContentRef> = buildSet {
        fun add(kind:ContentKind,ids:List<String>){ids.forEach {this.add(ContentRef(kind,it))}}
        add(ContentKind.SUBJECT,pack.subjects.map {it.id});add(ContentKind.UNIT,pack.chapters.map {it.id})
        add(ContentKind.QUIZ,pack.quizzes.map {it.id});add(ContentKind.QUESTION,pack.quizzes.flatMap {it.questions}.map {it.id})
        add(ContentKind.DECK,pack.decks.map {it.id});add(ContentKind.CARD,pack.decks.flatMap {it.cards}.map {it.id})
        add(ContentKind.NOTE,pack.notes.map {it.id});add(ContentKind.QA_BANK,pack.qaBanks.map {it.id});add(ContentKind.QA_PROMPT,pack.qaBanks.flatMap {it.questions}.map {it.id})
        add(ContentKind.DOCUMENT,pack.workspace.documents.map {it.id});add(ContentKind.AUDIO,pack.workspace.audioNotes.map {it.id})
        add(ContentKind.PLAYLIST,pack.workspace.audioPlaylists.map {it.id});add(ContentKind.EXAM,pack.workspace.examinations.map {it.id})
    }
    fun ownTags(pack:StudyPack,ref:ContentRef):List<String> = if(ref.kind==ContentKind.NOTE)KnowledgeTags.clean(pack.notes.find {it.id==ref.id}?.tags.orEmpty()) else pack.workspace.knowledge.tags.find {it.ref==ref}?.tags ?: CardTags.original(pack,ref)
}
/** Current-source checks and compare-and-set edits preserve unrelated workspace changes. */
object KnowledgeEdits {
    private fun present(pack:StudyPack,ref:ContentRef){ref.validate();require(ref in ContentCatalog.refs(pack)){"This content is unavailable"}}
    /** Only remove reviewed shortcut pointers that are still absent; restored content wins. */
    fun removeUnavailableShortcuts(pack:StudyPack,expected:Set<ContentRef>):KnowledgeState {
        expected.forEach(ContentRef::validate)
        val missing=expected-ContentCatalog.refs(pack)
        val old=pack.workspace.knowledge
        return old.copy(favourites=old.favourites-missing,pins=old.pins.filterNot {it in missing},recent=old.recent.filterNot {it.ref in missing}).also {it.validate()}
    }
    fun opened(pack:StudyPack,ref:ContentRef,now:Long):KnowledgeState {
        present(pack,ref);require(validTime(now));val old=pack.workspace.knowledge
        return old.copy(recent=(listOf(RecentContent(ref,now))+old.recent.filterNot {it.ref==ref}).take(100)).also {it.validate()}
    }
    fun favourite(pack:StudyPack,ref:ContentRef,expected:Boolean,value:Boolean):KnowledgeState {
        present(pack,ref);val old=pack.workspace.knowledge;require((ref in old.favourites)==expected){"Favourite changed. Refresh before editing."}
        return old.copy(favourites=if(value)old.favourites+ref else old.favourites-ref).also {it.validate()}
    }
    fun pin(pack:StudyPack,ref:ContentRef,expected:Boolean,value:Boolean):KnowledgeState {
        present(pack,ref);val old=pack.workspace.knowledge;require((ref in old.pins)==expected){"Pinned state changed. Refresh before editing."}
        return old.copy(pins=if(value)old.pins.filterNot {it==ref}+ref else old.pins-ref).also {it.validate()}
    }
    fun tags(pack:StudyPack,ref:ContentRef,expected:List<String>,value:List<String>,now:Long):StudyPack {
        present(pack,ref);require(validTime(now));val next=KnowledgeTags.clean(value);if(ref.kind==ContentKind.CARD)CardTags.validate(next) else KnowledgeTags.validate(next)
        require(ContentCatalog.ownTags(pack,ref)==expected){"Tags changed. Reopen the tag editor."}
        return if(ref.kind==ContentKind.NOTE)pack.copy(notes=pack.notes.map {if(it.id==ref.id)it.copy(tags=next,updatedAt=now) else it})
        else {
            val peers=CardTags.peers(pack,ref)
            val entries=if(next.isEmpty() && ref.kind!=ContentKind.CARD)emptyList() else peers.map {ContentTags(it,next)}
            pack.copy(workspace=pack.workspace.copy(knowledge=pack.workspace.knowledge.copy(tags=pack.workspace.knowledge.tags.filterNot {it.ref in peers}+entries)))
        }
    }
    fun relation(pack:StudyPack,expected:ContentRelation?,value:ContentRelation?):KnowledgeState {
        val old=pack.workspace.knowledge;val id=value?.id ?: requireNotNull(expected).id
        require(old.relations.find {it.id==id}==expected){"This relationship changed. Reopen it."}
        val next=value?.normalized()?.also {present(pack,it.from);present(pack,it.to);it.validate()}
        return old.copy(relations=old.relations.filterNot {it.id==id}+listOfNotNull(next)).also {it.validate()}
    }
}

/** Text/Anki interchange cannot represent native authored relationships or unified tags. */
object KnowledgeTransfer {
    fun warnings(pack:StudyPack,refs:Set<ContentRef>,cardTagsIncluded:Boolean=false):List<String> {
        val k=pack.workspace.knowledge
        val tagged=k.tags.any {it.ref in refs && it.tags.isNotEmpty() && (!cardTagsIncluded || it.ref.kind!=ContentKind.CARD)} || pack.notes.any {ContentRef(ContentKind.NOTE,it.id) in refs && it.tags.isNotEmpty()}
        val linked=k.relations.any {it.from in refs || it.to in refs}
        return if(tagged || linked)listOf(if(cardTagsIncluded)"Inherited content tags and relationships are not included in Anki. Direct card tags are included. Use StudyApp JSON or ZIP for native metadata; personal shortcuts are excluded from sharing." else "Unified tags and content relationships are not included in this text format. Use StudyApp JSON or ZIP to preserve them; personal shortcuts are excluded from sharing.") else emptyList()
    }
}
