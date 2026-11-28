package com.studyapp.android.features.knowledge

import android.net.Uri
import android.os.Bundle
import com.studyapp.engine.*

fun contentRoute(ref:ContentRef):String {ref.validate();return "content/${ref.kind.name}/${Uri.encode(ref.id)}"}
fun contentRef(route:String,args:Bundle?):ContentRef? {
    if(route.startsWith("subject/"))args?.getString("chapter")?.takeIf(::validId)?.let {return ContentRef(ContentKind.UNIT,it)}
    val kind=when {
        route.startsWith("subject/")->ContentKind.SUBJECT
        route.startsWith("quiz/")->ContentKind.QUIZ
        route.startsWith("deck/")->ContentKind.DECK
        route.startsWith("qa/")->ContentKind.QA_BANK
        route.startsWith("note/")->ContentKind.NOTE
        route.startsWith("document/")->ContentKind.DOCUMENT
        route.startsWith("content/")->runCatching {ContentKind.valueOf(args?.getString("kind").orEmpty())}.getOrNull()
        else->null
    } ?: return null
    return args?.getString("id")?.takeIf(::validId)?.let {ContentRef(kind,it)}
}
fun contentDestination(entry:IndexedContent):String? {
    fun id(value:String)=Uri.encode(value)
    return when(entry.ref.kind) {
        ContentKind.SUBJECT->"subject/${id(entry.ref.id)}"
        ContentKind.UNIT->entry.subjectId?.let {"subject/${id(it)}?chapter=${id(entry.ref.id)}"}
        ContentKind.QUIZ->"quiz/${id(entry.ref.id)}"
        ContentKind.DECK->"deck/${id(entry.ref.id)}"
        ContentKind.QA_BANK->"qa/${id(entry.ref.id)}"
        ContentKind.NOTE->"note/${id(entry.ref.id)}"
        ContentKind.DOCUMENT->"document/${id(entry.ref.id)}"
        ContentKind.AUDIO,ContentKind.PLAYLIST->entry.subjectId?.let {"audio/${id(it)}"}
        ContentKind.EXAM->"examinations"
        ContentKind.CARD,ContentKind.QUESTION,ContentKind.QA_PROMPT->entry.parent?.let {parent->when(parent.kind){ContentKind.QUIZ->"quiz/${id(parent.id)}";ContentKind.DECK->"deck/${id(parent.id)}";ContentKind.QA_BANK->"qa/${id(parent.id)}";else->null}}
    }
}
