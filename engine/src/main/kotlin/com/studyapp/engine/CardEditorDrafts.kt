package com.studyapp.engine

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable data class CardAudioBounds(val assetId:String,val start:String,val end:String)
@Serializable data class CardRegionBounds(val imageId:String,val ordinal:Int,val left:String,val top:String,val right:String,val bottom:String)
@Serializable data class CardEditorForm(
    val deckId:String,val cardId:String,val source:NativeCardSource,val preserveLegacy:Boolean=false,
    val typedEnabled:Boolean=source.typed!=null,
    val alternativesText:String=source.typed?.alternatives?.joinToString("\n").orEmpty(),val alternativesEdited:Boolean=false,
    val caseSensitive:Boolean=source.typed?.caseSensitive ?: false,
    val audioBounds:Map<String,CardAudioBounds> = emptyMap(),val regionBounds:Map<Int,CardRegionBounds> = emptyMap(),val formVersion:Int=1,
)
data class CardDraftPlan(val deck:Deck,val created:ContentRef,val savedVersion:String)

/** Group-wide publication is separate from raw form persistence and Android mask generation. */
object CardEditorDrafts {
    fun initial(deck:Deck,card:Flashcard?,id:String):CardEditorForm {
        require(card==null || card.id==id)
        val source=card?.native ?: NativeCardSource(id,NativeCardMode.BASIC,card?.front.orEmpty(),card?.back.orEmpty(),card?.hint.orEmpty(),typed=card?.typed,frontAudio=card?.frontAudio,backAudio=card?.backAudio)
        return CardEditorForm(deck.id,card?.id ?: id,source,preserveLegacy=card!=null && card.native==null)
    }
    fun form(text:String)=DraftFormat.json.decodeFromString<CardEditorForm>(text).also(::checkForm)
    fun encode(form:CardEditorForm):String {checkForm(form);return DraftFormat.json.encodeToString(form)}
    fun fields(form:CardEditorForm):List<String> {
        val s=form.source
        return listOf(s.front,s.back,s.hint,s.template.front,s.template.back,form.alternativesText)+s.typed?.alternatives.orEmpty()+
            s.occlusion?.let {listOf("media:${it.imageId}",it.originalImage,it.description)+it.maskedImages.values.map {id->"media:$id"}+it.regions.map {r->r.answer}}.orEmpty()+
            form.audioBounds.values.flatMap {listOf(it.start,it.end)}+form.regionBounds.values.flatMap {listOf(it.left,it.top,it.right,it.bottom)}
    }
    private fun checkForm(form:CardEditorForm){
        require(form.formVersion==1){"Unsupported card draft form"};require(validId(form.deckId) && validId(form.cardId) && validId(form.source.groupId))
        require(form.audioBounds.keys.all {it=="front" || it=="back"} && form.regionBounds.size<=20)
        form.audioBounds.values.forEach {require(validMediaId(it.assetId))}
        form.regionBounds.forEach {(id,b)->require(id==b.ordinal && id in 1..1000 && validMediaId(b.imageId))}
        fields(form).forEach(TextEdits::checkText)
    }
    fun seconds(ms:Long)=BigDecimal.valueOf(ms,3).stripTrailingZeros().toPlainString()
    fun percent(units:Int)=BigDecimal.valueOf(units.toLong(),2).stripTrailingZeros().toPlainString()
    fun audioBounds(cue:CardAudio)=CardAudioBounds(cue.assetId,seconds(cue.startMs),seconds(cue.endMs))
    fun regionBounds(plan:ImageOcclusion,region:OcclusionRegion)=CardRegionBounds(plan.imageId,region.ordinal,percent(region.left),percent(region.top),percent(region.right),percent(region.bottom))
    private fun millis(text:String):Long {
        require(Regex("[0-9]{1,5}(\\.[0-9]{1,3})?").matches(text)){"Enter seconds with at most three decimal places"}
        return BigDecimal(text).movePointRight(3).longValueExact()
    }
    private fun units(text:String):Int {
        require(Regex("[0-9]{1,3}(\\.[0-9]{1,2})?").matches(text)){"Enter percentages from 0 to 100 with at most two decimal places"}
        return BigDecimal(text).movePointRight(2).intValueExact()
    }
    fun audio(cue:CardAudio,raw:CardAudioBounds)=cue.copy(startMs=millis(raw.start),endMs=millis(raw.end)).also {require(cue.assetId==raw.assetId){"Audio selection changed; discard the old bounds before editing"};it.validate()}
    fun region(region:OcclusionRegion,raw:CardRegionBounds)=region.copy(left=units(raw.left),top=units(raw.top),right=units(raw.right),bottom=units(raw.bottom)).also {require(region.ordinal==raw.ordinal);it.validateGeometry()}
    fun decode(form:CardEditorForm):NativeCardSource {
        checkForm(form)
        fun cue(side:String,current:CardAudio?):CardAudio?=form.audioBounds[side]?.let {audio(requireNotNull(current){"Audio selection was removed; discard its unfinished bounds"},it)} ?: current
        val source=form.source
        require(source.front.isNotBlank() && source.front.length<=20000){"Use a card front of 1–20,000 characters. Your draft text is kept."}
        require(source.back.length<=40000 && source.hint.length<=10000){"Use at most 40,000 characters for the back and 10,000 for the hint. Your draft text is kept."}
        require(source.template.front.length<=5000 && source.template.back.length<=5000){"Use at most 5,000 characters per template. Your draft text is kept."}
        val typed=if(!form.typedEnabled)null else TypedRecall(if(form.alternativesEdited)form.alternativesText.lines().map(String::trim).filter(String::isNotBlank) else source.typed?.alternatives ?: emptyList(),form.caseSensitive)
        val occlusion=source.occlusion?.let {plan->
            require(form.regionBounds.keys.all {id->plan.regions.any {it.ordinal==id}}){"A region was removed; discard its unfinished bounds"}
            plan.copy(regions=plan.regions.map {r->form.regionBounds[r.ordinal]?.let {raw->require(raw.imageId==plan.imageId){"The diagram changed; discard its old bounds"};region(r,raw)} ?: r})
        }
        require(form.regionBounds.isEmpty() || occlusion!=null){"The diagram was removed; discard its unfinished bounds"}
        val next=source.copy(typed=typed,frontAudio=cue("front",source.frontAudio),backAudio=cue("back",source.backAudio),occlusion=occlusion)
        val variants=next.variants();require(variants.isNotEmpty())
        return next.copy(variant=next.variant.takeIf {it in variants} ?: variants.first()).also {it.validate(generated=false)}
    }
    fun decode(draft:EditorDraft):NativeCardSource {
        draft.validate();require(draft.kind==EditorKind.CARD);val form=form(draft.text.current)
        require(form.cardId==draft.target.id && form.deckId==draft.parent.id){"Draft card identity changed"}
        return decode(form)
    }
    private fun preparedSource(draft:EditorDraft,materialized:NativeCardSource?):NativeCardSource {
        val requested=decode(draft);val result=materialized ?: requested
        fun withoutMasks(s:NativeCardSource)=s.copy(occlusion=s.occlusion?.copy(maskedImages=emptyMap(),renderedFor=""))
        require(withoutMasks(requested)==withoutMasks(result)){"Card content changed while preparing images. Retry from the current draft."}
        result.validate();return result
    }
    fun prepare(pack:StudyPack,draft:EditorDraft,materialized:NativeCardSource?=null):CardDraftPlan {
        Portability.validate(pack);val form=form(draft.text.current);val source=preparedSource(draft,materialized)
        val deck=pack.decks.find {it.id==draft.parent.id} ?: error("The deck is missing. Your draft is kept; save a copy into an available deck.")
        val group=deck.cards.filter {(it.native?.groupId ?: it.id)==source.groupId}
        if(draft.sourceVersion==null){require(source.groupId==draft.target.id && group.isEmpty() && !reserved(pack,source.groupId)){"This card identity is retained in Trash/history. Save a copy with a new identity."}}
        else require(group.any {it.id==draft.target.id} && NativeCards.version(group)==draft.sourceVersion){"Saved card group changed or was removed. Your draft is kept; save a copy or review the saved version."}
        val next=NativeCards.replace(deck,source,draft.sourceVersion ?: NativeCards.version(emptyList()),form.preserveLegacy)
        val generated=next.cards.filter {(it.native?.groupId ?: it.id)==source.groupId}
        if(draft.sourceVersion==null)require(generated.none {reserved(pack,it.id)}){"A generated card identity is retained in Trash/history. Save a copy."}
        val candidate=pack.copy(decks=pack.decks.map {if(it.id==next.id)next else it})
        val active=LearningCatalog.items(candidate.decks,candidate.notes,candidate.qaBanks).map {it.itemId}.toSet()
        // The repository reconciles schedules atomically; validate the same reachable graph here.
        Portability.validate(candidate.copy(learningStates=candidate.learningStates.filter {it.itemId in active},recallPolicies=RecallPolicies.reachable(candidate)))
        val anchor=generated.find {it.id==draft.target.id} ?: generated.first()
        return CardDraftPlan(next,ContentRef(ContentKind.CARD,anchor.id),NativeCards.version(generated))
    }
    fun copy(pack:StudyPack,draft:EditorDraft,destination:ContentRef,groupId:String,materialized:NativeCardSource?=null):CardDraftPlan {
        Portability.validate(pack);destination.validate();require(destination.kind==ContentKind.DECK && validId(groupId))
        val source=preparedSource(draft,materialized);require(groupId!=source.groupId && !reserved(pack,groupId)){"Choose a new card group identity"}
        val deck=pack.decks.find {it.id==destination.id} ?: error("Choose an available flashcard deck")
        val copied=source.copy(groupId=groupId);val cards=NativeCards.generate(copied)
        val occupied=pack.decks.flatMap {it.cards}.map {it.id}.toSet()
        require(cards.none {it.id in occupied || reserved(pack,it.id)}){"Choose fresh card identities"}
        val next=deck.copy(cards=deck.cards+cards)
        Portability.validate(pack.copy(decks=pack.decks.map {if(it.id==next.id)next else it}))
        return CardDraftPlan(next,ContentRef(ContentKind.CARD,cards.first().id),NativeCards.version(cards))
    }
    private fun reserved(pack:StudyPack,id:String):Boolean {
        val ref=ContentRef(ContentKind.CARD,id)
        return pack.decks.any {d->d.cards.any {c->c.id==id || c.native?.groupId==id}} || pack.learningEvents.any {it.snapshot.kind==LearningKind.FLASHCARD && it.snapshot.itemId==id} ||
            pack.workspace.trash.any {ref in it.removed || it.content.decks.any {d->d.cards.any {c->c.id==id || c.native?.groupId==id}}} ||
            pack.workspace.editorSaves.any {it.created==ref} || pack.workspace.recoveryEvents.any {it.root==ref}
    }
}
