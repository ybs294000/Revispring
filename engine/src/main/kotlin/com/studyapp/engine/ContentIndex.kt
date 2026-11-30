package com.studyapp.engine

import org.jsoup.Jsoup

data class IndexedContent(val ref:ContentRef,val title:String,val subjectId:String?,val unitId:String?,val parent:ContentRef?,val body:String,val tags:List<String>,val archived:Boolean,val flavor:String=ref.kind.label) {
    internal val normalizedTitle=KnowledgeTags.normalize(title)
    internal val normalizedBody=KnowledgeTags.normalize(body)
}
data class ContentEdge(val from:ContentRef,val to:ContentRef,val label:String,val authored:Boolean=false)
data class ContentHit(val entry:IndexedContent,val snippet:String,val score:Int)
data class ContentSearch(val hits:List<ContentHit>,val total:Int)
data class ContentGraph(val nodes:List<IndexedContent>,val edges:List<ContentEdge>,val omitted:Int)

/** Ephemeral offline index. Budgets reject explicitly; no silent partial all-library search. */
class ContentIndex private constructor(val entries:List<IndexedContent>,val edges:List<ContentEdge>) {
    val byRef=entries.associateBy {it.ref}
    val tags:List<String> = KnowledgeTags.clean(entries.flatMap {it.tags}).sortedBy(KnowledgeTags::normalize)
    fun search(query:String,subject:String?=null,unit:String?=null,kinds:Set<ContentKind> = emptySet(),tags:Set<String> = emptySet(),includeArchived:Boolean=false,only:Set<ContentRef>?=null,offset:Int=0,limit:Int=50,checkActive:()->Unit={}):ContentSearch {
        require(query.length<=300 && offset>=0 && limit in 1..100)
        val terms=queryTerms(query);val normalizedTags=tags.map(KnowledgeTags::normalize).toSet()
        val result=entries.asSequence().filterIndexed {i,e->
            if(i%256==0)checkActive()
            (includeArchived || !e.archived) && (subject==null || e.subjectId==subject) && (unit==null || e.unitId==unit) && (kinds.isEmpty() || e.ref.kind in kinds) && (only==null || e.ref in only) && e.tags.map(KnowledgeTags::normalize).containsAll(normalizedTags)
        }.mapNotNull {e->
            val haystack=e.normalizedTitle+"\n"+e.normalizedBody+"\n"+e.tags.joinToString(" "){KnowledgeTags.normalize(it)}
            if(terms.any {!haystack.contains(it)})null else {
                val score=terms.sumOf {when{e.normalizedTitle==it->100;e.normalizedTitle.startsWith(it)->60;e.normalizedTitle.contains(it)->30;else->1}}
                val start=terms.map {e.normalizedBody.indexOf(it)}.filter {it>=0}.minOrNull()?.let {(it-40).coerceAtLeast(0)} ?: 0
                ContentHit(e,(if(start>0)"…" else "")+e.body.drop(start).take(180),score)
            }
        }.sortedWith(compareByDescending<ContentHit>{it.score}.thenBy {it.entry.normalizedTitle}.thenBy {it.entry.ref.key}).toList()
        checkActive();return ContentSearch(result.drop(offset).take(limit),result.size)
    }
    private fun relatedEntries(ref:ContentRef):List<IndexedContent> {
        val entry=byRef[ref] ?: return emptyList()
        val explicit=edges.filter {it.authored && (it.from==ref || it.to==ref)}.map {if(it.from==ref)it.to else it.from}
        val tags=entry.tags.map(KnowledgeTags::normalize).toSet()
        val shared=if(tags.isEmpty())emptyList() else entries.filter {it.ref!=ref && it.tags.any {t->KnowledgeTags.normalize(t) in tags}}.sortedWith(compareByDescending<IndexedContent>{it.tags.count {t->KnowledgeTags.normalize(t) in tags}}.thenBy {it.normalizedTitle}).map {it.ref}
        val hierarchy=edges.filter {!it.authored && (it.from==ref || it.to==ref)}.map {if(it.from==ref)it.to else it.from}
        return (explicit+shared+hierarchy).distinct().filter {it!=ref}.mapNotNull(byRef::get)
    }
    fun related(ref:ContentRef,limit:Int=50):List<IndexedContent> {require(limit in 1..100);return relatedEntries(ref).take(limit)}
    fun graph(ref:ContentRef,limit:Int=16):ContentGraph {
        require(limit in 2..40);val root=byRef[ref] ?: return ContentGraph(emptyList(),emptyList(),0)
        val neighbors=relatedEntries(ref);val nodes=listOf(root)+neighbors.take(limit-1);val refs=nodes.map {it.ref}.toSet()
        val rootTags=root.tags.map(KnowledgeTags::normalize).toSet()
        val shared=nodes.drop(1).mapNotNull {peer->peer.tags.firstOrNull {KnowledgeTags.normalize(it) in rootTags}?.let {ContentEdge(ref,peer.ref,"Shared tag: $it")}}
        return ContentGraph(nodes,(edges.filter {it.from in refs && it.to in refs}+shared).distinct(),(neighbors.size-(limit-1)).coerceAtLeast(0))
    }
    companion object {
        private fun queryTerms(query:String):List<String> {
            require(query.count {it=='"'}%2==0){"Close the quoted search phrase"}
            val terms=Regex("\"([^\"]+)\"|(\\S+)").findAll(query).map {KnowledgeTags.normalize(it.groups[1]?.value ?: it.groups[2]!!.value)}.filter {it.isNotBlank()}.toList()
            require(terms.size<=20){"Use at most 20 search terms"};return terms
        }
        fun build(pack:StudyPack,subject:String?=null,unit:String?=null,checkActive:()->Unit={}):ContentIndex {
            val entries=mutableListOf<IndexedContent>();val edges=mutableListOf<ContentEdge>();var chars=0L
            fun edge(value:ContentEdge){require(edges.size<100000){"Choose a smaller scope: too many content relationships"};edges.add(value)}
            val subjects=pack.subjects.associateBy {it.id};val knowledge=pack.workspace.knowledge
            val originalTags=CardTags.index(pack);val extra=knowledge.tags.associate {it.ref to it.tags};val known=ContentCatalog.refs(pack)
            val collections=known.filter {it.kind !in setOf(ContentKind.SUBJECT,ContentKind.UNIT,ContentKind.QUESTION,ContentKind.CARD,ContentKind.QA_PROMPT)}.associateBy {it.id}
            val tags=mutableMapOf<ContentRef,List<String>>()
            fun text(source:String):String {
                if(source.none {it in "<[$\\`*#|"})return source
                val rendered=RichText.render(source);val dom=Jsoup.parseBodyFragment(rendered.html)
                dom.select(".math-source").forEach {it.text(it.attr("data-tex"))}
                dom.select("img").forEach {it.after(org.jsoup.nodes.TextNode(it.attr("alt")))}
                return dom.body().wholeText()
            }
            fun add(kind:ContentKind,id:String,title:String,sid:String?,uid:String?,parent:ContentRef?,sources:List<String> = emptyList(),own:List<String> = emptyList(),flavor:String=kind.label,archived:Boolean=false) {
                checkActive();val ref=ContentRef(kind,id)
                val inherited=KnowledgeTags.clean(parent?.let {tags[it]}.orEmpty()+own+extra[ref].orEmpty());tags[ref]=inherited
                if(subject!=null && sid!=subject || unit!=null && uid!=unit && ref!=ContentRef(ContentKind.UNIT,unit))return
                require(entries.size<50000){"Choose a subject or chapter: this search would exceed 50,000 items"}
                require(sources.sumOf {it.length.toLong()}<=20_000_000-chars){"Choose a smaller scope: search text exceeds its memory budget"}
                val body=sources.joinToString("\n"){text(it)};chars+=body.length+title.length+inherited.sumOf {it.length}
                require(chars<=20_000_000){"Choose a smaller subject or chapter: search text exceeds its memory budget"}
                entries+=IndexedContent(ref,title,sid,uid,parent,body,inherited,archived || subjects[sid]?.archived==true,flavor)
                parent?.let {edge(ContentEdge(it,ref,"Contains"))}
                sources.filter {it.contains("note:") || it.contains("document:")}.forEach {source->
                    val dom=Jsoup.parseBodyFragment(RichText.render(source).html)
                    dom.select("a[href]").forEach {link->
                        val url=link.attr("href");val target=NoteLinks.target(url)?.let {ContentRef(ContentKind.NOTE,it)} ?: DocumentLinks.target(url)?.let {ContentRef(ContentKind.DOCUMENT,it.id)}
                        if(target!=null && target!=ref)edge(ContentEdge(ref,target,"Source link",true))
                    }
                }
            }
            fun parent(s:String,u:String?)=if(u==null)ContentRef(ContentKind.SUBJECT,s) else ContentRef(ContentKind.UNIT,u)
            pack.subjects.forEach {add(ContentKind.SUBJECT,it.id,it.name,it.id,null,null,archived=it.archived)}
            pack.chapters.forEach {add(ContentKind.UNIT,it.id,it.name,it.subjectId,it.id,ContentRef(ContentKind.SUBJECT,it.subjectId))}
            pack.quizzes.forEach {q->val ref=ContentRef(ContentKind.QUIZ,q.id);add(ref.kind,ref.id,q.title,q.subjectId,q.chapterId,parent(q.subjectId,q.chapterId),listOf(q.description));q.questions.forEachIndexed {i,v->add(ContentKind.QUESTION,v.id,"${q.title} · Question ${i+1}",q.subjectId,q.chapterId,ref,listOfNotNull(v.context?.title,v.context?.text,v.prompt,v.hint,v.explanation,QuestionText.correct(v))+v.options.map {it.text}+v.matching?.let {it.left.map {o->o.text}+it.right.map {o->o.text}}.orEmpty())}}
            pack.decks.forEach {d->val ref=ContentRef(ContentKind.DECK,d.id);add(ref.kind,ref.id,d.title,d.subjectId,d.chapterId,parent(d.subjectId,d.chapterId));d.cards.forEachIndexed {i,c->add(ContentKind.CARD,c.id,"${d.title} · Card ${i+1}",d.subjectId,d.chapterId,ref,listOfNotNull(c.front,c.back,c.hint,c.frontAudio?.label,c.backAudio?.label),extra[ContentRef(ContentKind.CARD,c.id)] ?: originalTags[ContentRef(ContentKind.CARD,c.id)].orEmpty())}}
            pack.notes.forEach {n->add(ContentKind.NOTE,n.id,n.title,n.subjectId,n.chapterId,parent(n.subjectId,n.chapterId),listOf(n.markdown),n.tags,if(n.sheet)"Revision sheet" else "Note");n.sourceIds.mapNotNull(collections::get).filter {it!=ContentRef(ContentKind.NOTE,n.id)}.forEach {edge(ContentEdge(ContentRef(ContentKind.NOTE,n.id),it,"Created from",true))}}
            pack.qaBanks.forEach {b->val ref=ContentRef(ContentKind.QA_BANK,b.id);add(ref.kind,ref.id,b.title,b.subjectId,b.chapterId,parent(b.subjectId,b.chapterId));b.questions.forEachIndexed {i,q->add(ContentKind.QA_PROMPT,q.id,"${b.title} · Prompt ${i+1}",b.subjectId,b.chapterId,ref,listOf(q.prompt,q.answer)+q.keywords.required+q.keywords.supporting)}}
            pack.workspace.documents.forEach {d->add(ContentKind.DOCUMENT,d.id,d.title,d.subjectId,d.unitId,parent(d.subjectId,d.unitId),d.annotations.map {it.text}+d.bookmarks.map {it.label})}
            pack.workspace.audioNotes.forEach {a->add(ContentKind.AUDIO,a.id,a.title,a.subjectId,a.unitId,parent(a.subjectId,a.unitId),listOf(a.note)+a.bookmarks.map {it.label})}
            val tracks=pack.workspace.audioNotes.associateBy {it.id}
            pack.workspace.audioPlaylists.forEach {p->val ref=ContentRef(ContentKind.PLAYLIST,p.id);add(ref.kind,ref.id,p.title,p.subjectId,p.unitId,parent(p.subjectId,p.unitId),p.trackIds.mapNotNull {tracks[it]?.title});p.trackIds.forEach {edge(ContentEdge(ref,ContentRef(ContentKind.AUDIO,it),"Includes track",true))}}
            pack.workspace.examinations.forEach {e->add(ContentKind.EXAM,e.id,e.title,e.subjectId,null,parent(e.subjectId,null),e.topics.map {it.title}+e.milestones.map {it.title},archived=e.archived)}
            knowledge.relations.forEach {r->edge(ContentEdge(r.from,r.to,r.label.ifBlank {r.kind.label},true));if(r.kind==RelationKind.RELATED)edge(ContentEdge(r.to,r.from,r.label.ifBlank {r.kind.label},true))}
            checkActive();return ContentIndex(entries,edges.distinct())
        }
    }
}
