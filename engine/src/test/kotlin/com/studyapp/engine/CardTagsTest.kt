package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class CardTagsTest {
    private fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}
    private fun pack(tags:List<String> = listOf("biology","cells")):StudyPack {
        val model=AnkiModel("10","Basic",fields=listOf("Front","Back"),templates=listOf(AnkiTemplate("Forward","{{Front}}","{{Back}}"),AnkiTemplate("Reverse","{{Back}}","{{Front}}")))
        val note=AnkiNote("20","10","original-guid",listOf("Cell","Nucleus"),tags)
        val cards=(0..1).map {i->Flashcard("card-$i","Front $i","Back $i",ankiOrigin=AnkiCardOrigin("20",i,null,hash("Front $i"),hash("Back $i")))}
        val archive=AnkiArchive("archive","input.apkg","0".repeat(64),0,listOf(model),listOf(note),cards.mapIndexed {i,c->c.id to AnkiCardRecord("${30+i}","20","40",i,0,0,0,0,0,0,0,0,0)}.toMap(),mapOf("40" to "Biology"))
        return StudyPack(subjects=listOf(Subject("subject","Science")),decks=listOf(Deck("deck","subject",title="Imported",cards=cards,ankiArchiveId="archive")),ankiArchives=listOf(archive))
    }
    private val ref=ContentRef(ContentKind.CARD,"card-0")
    @Test fun originalTagsAreUnifiedAndSearchableWithoutChangingImportIdentity(){
        val p=pack();Portability.validate(p)
        assertEquals(listOf("biology","cells"),ContentCatalog.ownTags(p,ref))
        val found=ContentIndex.build(p).search("",tags=setOf("BIOLOGY"))
        assertEquals(setOf("card-0","card-1"),found.hits.map {it.entry.ref.id}.toSet())
        assertEquals(p.ankiArchives,Portability.decode(Portability.encode(p)).ankiArchives)
    }
    @Test fun tagEditsUpdateAllOriginalNoteVariantsAndExportButNeverProvenance(){
        val p=pack();val next=KnowledgeEdits.tags(p,ref,listOf("biology","cells"),listOf("exam","名詞"),100)
        Portability.validate(next);assertEquals(p.ankiArchives,next.ankiArchives)
        assertEquals(listOf("exam","名詞"),ContentCatalog.ownTags(next,ContentRef(ContentKind.CARD,"card-1")))
        val exported=AnkiExport.plan(next,setOf("deck"),emptyMap(),false,100)
        assertEquals(1,exported.notes.size);assertEquals(listOf("exam","名詞"),exported.notes.single().tags)
        assertEquals("original-guid",exported.notes.single().guid)
        assertThrows(IllegalArgumentException::class.java){KnowledgeEdits.tags(next,ref,listOf("biology","cells"),emptyList(),101)}
    }
    @Test fun removingEveryTagSuppressesOriginalsAndSurvivesSharingTrashAndRestore(){
        val p=KnowledgeEdits.tags(pack(),ref,listOf("biology","cells"),emptyList(),100)
        val shared=SelectedBundle.select(p,BundleSelection(collectionIds=setOf("deck")))
        assertTrue(ContentCatalog.ownTags(shared,ref).isEmpty());assertTrue(AnkiExport.plan(shared,setOf("deck"),emptyMap(),false,100).notes.all {it.tags.isEmpty()})
        val root=ContentRef(ContentKind.DECK,"deck");val snap=RecoverySnapshots.capture(p,root,200,"delete")
        val deleted=RecoveryEngine.delete(p,root,snap.definitionVersion(),200,"delete").pack
        val restored=RecoveryEngine.restore(Portability.decode(Portability.encode(deleted)),"delete",300,"restore").pack
        assertTrue(ContentCatalog.ownTags(restored,ref).isEmpty());assertEquals(p.ankiArchives,restored.ankiArchives)
    }
    @Test fun largeOriginalTagsRemainCompleteInNativeCopiesAndExports(){
        val tags=(1..1000).map {"$it-"+"x".repeat(290)};val p=pack(tags)
        val source=ContentRef(ContentKind.DECK,"deck")
        val copy=ContentDuplication.prepare(p,source,"Copy",ContentDuplication.version(p,source),100).content
        assertTrue(copy.ankiArchives.isEmpty());assertTrue(copy.decks.single().ankiArchiveId==null)
        copy.decks.single().cards.forEach {assertEquals(tags,ContentCatalog.ownTags(copy,ContentRef(ContentKind.CARD,it.id)))}
        assertEquals(tags,AnkiExport.plan(copy,setOf(copy.decks.single().id),emptyMap(),false,100).notes.first().tags)
        assertEquals(copy,Portability.decode(Portability.encode(copy)))
        assertThrows(IllegalArgumentException::class.java){KnowledgeTags.validate(tags)}
        assertThrows(IllegalArgumentException::class.java){CardTags.validate(tags+"one-more")}
    }

    @Test fun ankiWarningsDistinguishIncludedCardTagsFromOmittedInheritedMetadata(){
        val p=pack();val direct=KnowledgeEdits.tags(p,ref,listOf("biology","cells"),listOf("exam"),100)
        val refs=ContentCatalog.refs(direct)
        assertTrue(KnowledgeTransfer.warnings(direct,refs,cardTagsIncluded=true).isEmpty())
        assertTrue(KnowledgeTransfer.warnings(direct,refs).single().contains("text format"))
        val inherited=KnowledgeEdits.tags(direct,ContentRef(ContentKind.SUBJECT,"subject"),emptyList(),listOf("Science"),101)
        val warning=AnkiExport.plan(inherited,setOf("deck"),emptyMap(),false,102).warnings
        assertTrue(warning.any {it.contains("Direct card tags are included")})
    }
}
