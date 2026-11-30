package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test

class CardEditorDraftsTest {
    private fun source(mode:NativeCardMode=NativeCardMode.BASIC)=NativeCardSource("group",mode,if(mode==NativeCardMode.CLOZE)"{{c1::ATP}} carries {{c2::energy}}" else "Front","Back")
    private fun pack(source:NativeCardSource=source()):StudyPack=StudyPack(subjects=listOf(Subject("s","Biology")),decks=listOf(Deck("deck","s",title="Cells",cards=NativeCards.generate(source)),Deck("dest","s",title="Rescue")))
    private fun draft(form:CardEditorForm,version:String?=null)=EditorDraft("journal",EditorKind.CARD,ContentRef(ContentKind.CARD,form.cardId),ContentRef(ContentKind.DECK,form.deckId),version,"Card",100,TextEdits.fresh(CardEditorDrafts.encode(form),100))
    private fun existing(pack:StudyPack,card:Flashcard=pack.decks.first().cards.first()):EditorDraft {
        val deck=pack.decks.first();val form=CardEditorDrafts.initial(deck,card,card.id)
        return draft(form,NativeCards.version(deck.cards.filter {(it.native?.groupId ?: it.id)==form.source.groupId}))
    }
    private fun changed(record:EditorDraft,form:CardEditorForm)=record.copy(text=TextEdits.change(record.text,CardEditorDrafts.encode(form),200,"edit"))
    private fun imageSource():NativeCardSource {
        val plan=ImageOcclusion("a".repeat(64),listOf(OcclusionRegion(1,1000,1000,9000,9000,"Nucleus"))).let {it.copy(maskedImages=mapOf(1 to "b".repeat(64)),renderedFor=it.geometryKey())}
        return source(NativeCardMode.IMAGE_OCCLUSION).copy(occlusion=plan)
    }
    @Test fun rawTypedAnswersKeepSeparatorsUnicodeAndUndoAcrossPrivateReopen(){
        val p=pack();val record=existing(p);val initial=CardEditorDrafts.form(record.text.current)
        val form=initial.copy(typedEnabled=true,alternativesText=" ATP\n\nनमस्ते 😀\n",alternativesEdited=true)
        val edited=changed(record,form);val reopened=DraftFormat.decode(DraftFormat.encode(edited));assertEquals(form,CardEditorDrafts.form(reopened.text.current))
        assertEquals(listOf("ATP","नमस्ते 😀"),CardEditorDrafts.decode(reopened).typed!!.alternatives)
        val undone=TextEdits.undo(reopened.text,300);assertEquals(initial,CardEditorDrafts.form(undone.current));assertEquals(form,CardEditorDrafts.form(TextEdits.redo(undone,400).current))
        assertEquals(p.decks.first().cards,pack().decks.first().cards)
    }
    @Test fun untouchedImportedTypedAnswerNewlinesAreNotSplitByUnrelatedEdits(){
        val p=pack(source().copy(typed=TypedRecall(listOf("ATP\nADP"))));val record=existing(p)
        val form=CardEditorDrafts.form(record.text.current).let {it.copy(source=it.source.copy(hint="A new hint"))}
        assertEquals(listOf("ATP\nADP"),CardEditorDrafts.decode(changed(record,form)).typed!!.alternatives)
        val split=form.copy(alternativesEdited=true,alternativesText="ATP\n\nADP\n");assertEquals(listOf("ATP","ADP"),CardEditorDrafts.decode(changed(record,split)).typed!!.alternatives)
    }
    @Test fun pendingAudioBoundsNeverInventZeroAndRejectExcessPrecisionOrWrongAssets(){
        val cue=CardAudio("a".repeat(64),1000,3000,"Recall")
        val form=CardEditorForm("deck","group",source().copy(frontAudio=cue),audioBounds=mapOf("front" to CardAudioBounds(cue.assetId,"-","3.000")))
        assertEquals("-",CardEditorDrafts.form(CardEditorDrafts.encode(form)).audioBounds.getValue("front").start)
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.decode(form)}
        val accepted=form.copy(audioBounds=mapOf("front" to CardAudioBounds(cue.assetId,"1.125","3.500")))
        assertEquals(cue.copy(startMs=1125,endMs=3500),CardEditorDrafts.decode(accepted).frontAudio)
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.decode(accepted.copy(audioBounds=mapOf("front" to CardAudioBounds(cue.assetId,"1.0001","3.5"))))}
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.decode(accepted.copy(audioBounds=mapOf("front" to CardAudioBounds("b".repeat(64),"1","3"))))}
    }
    @Test fun pendingRegionBoundsRetainRawDigitsAndRequireMatchingMaterialisation(){
        val source=imageSource();val p=pack(source);val record=existing(p);val initial=CardEditorDrafts.form(record.text.current)
        val bounds=CardEditorDrafts.regionBounds(source.occlusion!!,source.occlusion!!.regions.single())
        val raw=initial.copy(regionBounds=mapOf(1 to bounds.copy(left="-")));assertEquals(raw,CardEditorDrafts.form(CardEditorDrafts.encode(raw)));assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.decode(raw)}
        val edited=changed(record,initial.copy(regionBounds=mapOf(1 to bounds.copy(left="12.50"))));val requested=CardEditorDrafts.decode(edited);assertEquals(1250,requested.occlusion!!.regions.single().left)
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.prepare(p,edited)}
        val materialized=requested.copy(occlusion=requested.occlusion!!.let {it.copy(maskedImages=mapOf(1 to "c".repeat(64)),renderedFor=it.geometryKey())})
        assertEquals(1250,CardEditorDrafts.prepare(p,edited,materialized).deck.cards.single().native!!.occlusion!!.regions.single().left)
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.prepare(p,edited,materialized.copy(front="Unreviewed change"))}
    }
    @Test fun allNativeModesPublishAndCopyWithIndependentIdsAndIdenticalFaces(){
        val sources=NativeCardMode.entries.map {mode->if(mode==NativeCardMode.IMAGE_OCCLUSION)imageSource() else source(mode)}
        sources.forEach {source->
            val p=pack(source);val record=existing(p);val plan=CardEditorDrafts.prepare(p,record)
            assertEquals(p.decks.first(),plan.deck)
            val copied=CardEditorDrafts.copy(p,record,ContentRef(ContentKind.DECK,"dest"),"fresh-group")
            assertEquals(p.decks.first().cards.map {it.front to it.back},copied.deck.cards.map {it.front to it.back});assertTrue(copied.deck.cards.none {c->p.decks.first().cards.any {it.id==c.id}})
            assertTrue(copied.deck.cards.all {it.native!!.groupId=="fresh-group"});assertEquals("dest",copied.deck.id)
        }
    }
    @Test fun wholeGroupConflictsRejectAndLatestSiblingOrderMetadataAndLegacyFieldsStay(){
        val p=pack(source(NativeCardMode.REVERSED));val record=existing(p);val form=CardEditorDrafts.form(record.text.current).let {it.copy(source=it.source.copy(hint="Private hint"))};val edited=changed(record,form)
        val sibling=Flashcard("sibling","Another question","Answer")
        val current=p.copy(decks=p.decks.map {if(it.id=="deck")it.copy(title="Renamed",cards=listOf(sibling)+it.cards) else it})
        val next=CardEditorDrafts.prepare(current,edited).deck;assertEquals("Renamed",next.title);assertEquals(sibling,next.cards.first());assertTrue(next.cards.drop(1).all {it.hint=="Private hint"})
        val changedGroup=p.copy(decks=p.decks.map {if(it.id=="deck")it.copy(cards=NativeCards.generate(source(NativeCardMode.REVERSED).copy(back="External update"))) else it})
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.prepare(changedGroup,edited)}
        assertTrue(CardEditorDrafts.copy(changedGroup,edited,ContentRef(ContentKind.DECK,"dest"),"rescue-group").deck.cards.all {it.hint=="Private hint"})
        val legacy=Flashcard("legacy","Front","Back");val legacyPack=p.copy(decks=listOf(p.decks.first().copy(cards=listOf(legacy))))
        val legacyDraft=existing(legacyPack,legacy);val legacyForm=CardEditorDrafts.form(legacyDraft.text.current)
        assertNull(CardEditorDrafts.prepare(legacyPack,changed(legacyDraft,legacyForm.copy(source=legacyForm.source.copy(hint="Updated")))).deck.cards.single().native)
    }
    @Test fun changingASelectedVariantCanReanchorNormalSaveWithoutInventingACopy(){
        val basic=pack(source(NativeCardMode.REVERSED));val p=basic.copy(learningStates=basic.decks.first().cards.map {LearningState(it.id,"deck",LearningKind.FLASHCARD,100)});val record=existing(p,p.decks.first().cards.last());val old=CardEditorDrafts.form(record.text.current)
        val edited=changed(record,old.copy(source=old.source.copy(mode=NativeCardMode.BASIC,variant=1)));val result=CardEditorDrafts.prepare(p,edited)
        assertEquals("group",result.created.id);assertNotEquals(record.target,result.created);assertEquals(1,result.deck.cards.size)
        EditorSaveReceipt("operation",record.id,record.kind,record.target,record.parent,edited.text.revision,edited.text.digest,record.sourceVersion,result.savedVersion,300,result.created).validate()
        val empty=p.copy(decks=p.decks.map {it.copy(cards=emptyList())},learningStates=emptyList());val source=source(NativeCardMode.CLOZE).copy(front="Only {{c2::ATP}}",variant=2)
        val fresh=draft(CardEditorForm("deck","group",source));val created=CardEditorDrafts.prepare(empty,fresh);assertEquals(NativeCards.id("group",2),created.created.id)
        val original=pack(source());val cloze=pack(source(NativeCardMode.CLOZE));val c=existing(cloze,cloze.decks.first().cards.last());val f=CardEditorDrafts.form(c.text.current)
        assertEquals("group",CardEditorDrafts.prepare(cloze,changed(c,f.copy(source=f.source.copy(front="Only {{c1::ATP}}")))).created.id)
        assertEquals(1,original.decks.first().cards.size)
    }
    @Test fun oversizedRawSourceAndStructuredUndoImagesStayRecoverable(){
        val p=pack(imageSource());val record=existing(p);val original=CardEditorDrafts.form(record.text.current)
        val form=original.copy(source=original.source.copy(front="p".repeat(20001)+" नमस्ते 😀"))
        val edited=changed(record,form);assertEquals(form,CardEditorDrafts.form(DraftFormat.decode(DraftFormat.encode(edited)).text.current));assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.decode(edited)}
        val removed=changed(edited,form.copy(source=source()));assertEquals(setOf("a".repeat(64),"b".repeat(64)),DraftForms.media(removed))
    }
    @Test fun invalidUnicodeVersionsIdentityAndHistoricalCardReuseReject(){
        val p=pack();val record=existing(p);val form=CardEditorDrafts.form(record.text.current)
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.encode(form.copy(source=form.source.copy(front="\uD800")))}
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.form(CardEditorDrafts.encode(form).replace("\"formVersion\":1","\"formVersion\":2"))}
        assertThrows(IllegalArgumentException::class.java){DraftForms.checkIdentity(EditorKind.CARD,record.text.current,ContentRef(ContentKind.CARD,"other"),record.parent)}
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.copy(p,record,ContentRef(ContentKind.DECK,"dest"),"group")}
        val old=Flashcard("deleted","Old front","Old back");val snapshot=LearningCatalog.items(listOf(Deck("old-deck","s",title="Old",cards=listOf(old))),emptyList(),emptyList()).single()
        val history=p.copy(decks=p.decks.map {it.copy(cards=emptyList())},learningEvents=listOf(LearningEvent("event",snapshot,rating=Rating.GOOD,at=100,scheduled=false,nextDueAt=null)))
        val create=draft(CardEditorForm("deck","deleted",source().copy(groupId="deleted")))
        assertThrows(IllegalArgumentException::class.java){CardEditorDrafts.prepare(history,create)}
    }
}
