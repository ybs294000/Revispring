package com.studyapp.engine

/** Editable overlays never mutate immutable Anki source provenance or import identities. */
object CardTags {
    fun validate(tags:List<String>){require(tags.size<=1000 && tags==KnowledgeTags.clean(tags) && tags.all {it.length in 1..300}){"Use up to 1,000 distinct card tags of 1–300 characters"}}
    fun index(pack:StudyPack):Map<ContentRef,List<String>> {
        val archives=pack.ankiArchives.associateBy {it.id}
        val normalized=archives.mapValues {(_,archive)->archive.notes.associate {it.id to KnowledgeTags.clean(it.tags)}}
        return buildMap {
            pack.decks.forEach {deck->val archive=archives[deck.ankiArchiveId]
                if(archive!=null){val notes=normalized.getValue(archive.id);deck.cards.forEach {card->
                    val note=archive.cards[card.id]?.noteId ?: card.ankiOrigin?.noteId
                    if(note!=null)put(ContentRef(ContentKind.CARD,card.id),notes[note].orEmpty())
                }}
            }
        }
    }
    fun original(pack:StudyPack,ref:ContentRef):List<String>{
        if(ref.kind!=ContentKind.CARD)return emptyList()
        val deck=pack.decks.find {d->d.cards.any {it.id==ref.id}} ?: return emptyList()
        val card=deck.cards.find {it.id==ref.id} ?: return emptyList()
        val archive=pack.ankiArchives.find {it.id==deck.ankiArchiveId} ?: return emptyList()
        val note=archive.cards[card.id]?.noteId ?: card.ankiOrigin?.noteId ?: return emptyList()
        return KnowledgeTags.clean(archive.notes.find {it.id==note}?.tags.orEmpty())
    }
    fun peers(pack:StudyPack,ref:ContentRef):Set<ContentRef>{
        if(ref.kind!=ContentKind.CARD)return setOf(ref)
        val deck=pack.decks.find {d->d.cards.any {it.id==ref.id}} ?: return setOf(ref)
        val archive=pack.ankiArchives.find {it.id==deck.ankiArchiveId} ?: return setOf(ref)
        val note=archive.cards[ref.id]?.noteId ?: return setOf(ref)
        return pack.decks.filter {it.ankiArchiveId==archive.id}.flatMap {it.cards}.filter {archive.cards[it.id]?.noteId==note}.map {ContentRef(ContentKind.CARD,it.id)}.toSet()
    }
}
