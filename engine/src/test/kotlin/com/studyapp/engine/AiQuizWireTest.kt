package com.studyapp.engine

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AiQuizWireTest {
    private fun request()=AiRequest("wire-test",AiTask.QUIZ,"Make a quiz",listOf(AiSource(ContentRef(ContentKind.NOTE,"n"),"Cells","ATP stores energy.","a".repeat(64))),"s",createdAt=1)
    private fun envelope(item:String)="""{"version":1,"title":"Quiz","items":[$item]}"""
    private fun decode(item:String)=AiAuthoring.decode(envelope(item),request())

    @Test fun typedChoiceAndTruthBecomeCanonicalAnswersWithoutGuessingText(){
        val single=decode("""{"type":"SINGLE","prompt":"Energy?","options":["ATP","DNA"],"correctIndex":0,"context":null}""").items.single()
        assertEquals(listOf(0),single.correct)
        val truth=decode("""{"type":"TRUE_FALSE","prompt":"ATP stores energy","truth":true,"context":null}""").items.single()
        assertEquals(listOf("True","False"),truth.options);assertEquals(listOf(0),truth.correct)
        val falsehood=decode("""{"type":"TRUE_FALSE","prompt":"DNA is ATP","truth":false}""").items.single()
        assertEquals(listOf(1),falsehood.correct)
    }

    @Test fun conflictsWrongJsonTypesAndOutOfRangeChoicesReject(){
        val bad=listOf(
            """{"type":"SINGLE","prompt":"Q","options":["A","B"],"correctIndex":"0"}""",
            """{"type":"SINGLE","prompt":"Q","options":["A","B"],"correctIndex":2}""",
            """{"type":"SINGLE","prompt":"Q","options":["A","B"],"correctIndex":0,"correct":[0]}""",
            """{"type":"MULTIPLE","prompt":"Q","options":["A","B"],"correctIndex":0}""",
            """{"type":"TRUE_FALSE","prompt":"Q","truth":"true"}""",
            """{"type":"TRUE_FALSE","prompt":"Q","truth":true,"options":["True","False"]}"""
        )
        bad.forEach { assertThrows(IllegalArgumentException::class.java){decode(it)} }
    }

    @Test fun capturedProviderFailureNeverSilentlyBecomesAValidQuestion(){
        val captured=checkNotNull(javaClass.getResource("/ai-groq-invalid-choice.json")).readText()
        assertThrows(IllegalArgumentException::class.java){AiAuthoring.decode(captured,request())}
    }

    @Test fun passageConversionIsExplicitAndLegacyAnswersStillDecode(){
        val item=decode("""{"type":"SINGLE","prompt":"Q","options":["A","B"],"correctIndex":0,"context":{"kind":"CASE","title":"Cells","text":"A cell uses ATP."}}""").items.single()
        assertEquals("CASE",item.passageKind);assertEquals("A cell uses ATP.",item.passageText)
        assertEquals(listOf(1),decode("""{"type":"SINGLE","prompt":"Q","options":["A","B"],"correct":[1]}""").items.single().correct)
        assertThrows(IllegalArgumentException::class.java){decode("""{"type":"SINGLE","prompt":"Q","options":["A","B"],"correctIndex":0,"context":null,"passageKind":"NONE"}""")}
    }

    @Test fun schemaHasEightClosedTypeSpecificBranchesWithNoIrrelevantAnswerSlots(){
        val schema=AiAuthoring.schema(AiTask.QUIZ)
        val variants=schema["properties"]!!.jsonObject["items"]!!.jsonObject["items"]!!.jsonObject["anyOf"]!!.jsonArray
        assertEquals(8,variants.size)
        val fields=variants.associate { v-> val obj=v.jsonObject;val props=obj["properties"]!!.jsonObject
            assertFalse(obj["additionalProperties"]!!.jsonPrimitive.boolean)
            assertEquals(props.keys,obj["required"]!!.jsonArray.map {it.jsonPrimitive.content}.toSet())
            props["type"]!!.jsonObject["enum"]!!.jsonArray.single().jsonPrimitive.content to props.keys
        }
        assertTrue("correctIndex" in fields.getValue("SINGLE"));assertFalse("answer" in fields.getValue("SINGLE"))
        assertTrue("truth" in fields.getValue("TRUE_FALSE"));assertFalse("options" in fields.getValue("TRUE_FALSE"))
        assertEquals(QuestionType.entries.map {it.name}.toSet(),fields.keys)
    }
}
