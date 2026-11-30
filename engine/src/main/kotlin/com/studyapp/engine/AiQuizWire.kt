package com.studyapp.engine

import kotlinx.serialization.json.*

/** Typed provider envelopes avoid asking the model to populate irrelevant answer fields. */
internal object AiQuizWire {
    private fun string()=buildJsonObject {put("type","string")}
    private fun integer()=buildJsonObject {put("type","integer")}
    private fun boolean()=buildJsonObject {put("type","boolean")}
    private fun index()=buildJsonObject {put("type","integer");put("enum",JsonArray((0..11).map(::JsonPrimitive)))}
    private fun strings()=array(string())
    private fun array(item:JsonElement)=buildJsonObject {put("type","array");put("items",item)}
    private fun enumeration(vararg values:String)=buildJsonObject {put("type","string");put("enum",JsonArray(values.map(::JsonPrimitive)))}
    private fun obj(fields:Map<String,JsonElement>)=buildJsonObject {
        put("type","object");put("properties",JsonObject(fields));put("required",JsonArray(fields.keys.map(::JsonPrimitive)));put("additionalProperties",false)
    }
    fun schema():JsonObject {
        val context=buildJsonObject {put("anyOf",JsonArray(listOf(
            obj(linkedMapOf("kind" to enumeration("PASSAGE","CASE"),"title" to string(),"text" to string())),
            buildJsonObject {put("type","null")},
        )))}
        val variants=QuestionType.entries.map {type->
            val fields=linkedMapOf<String,JsonElement>("type" to enumeration(type.name),"prompt" to string(),"hint" to string(),"explanation" to string(),"context" to context)
            when(type){
                QuestionType.SINGLE->{fields["options"]=strings();fields["correctIndex"]=index()}
                QuestionType.MULTIPLE->{fields["options"]=strings();fields["correct"]=array(index())}
                QuestionType.TRUE_FALSE->fields["truth"]=boolean()
                QuestionType.NUMERICAL->{fields["answer"]=string();fields["absoluteTolerance"]=string();fields["relativeTolerance"]=string()}
                QuestionType.FILL_BLANKS->fields["blanks"]=array(obj(linkedMapOf("label" to string(),"accepted" to strings(),"caseSensitive" to boolean())))
                QuestionType.MATCHING->{fields["left"]=strings();fields["right"]=strings();fields["matches"]=array(index())}
                QuestionType.ORDERING->{fields["options"]=strings();fields["order"]=array(index())}
                QuestionType.DESCRIPTIVE->{fields["answer"]=string();fields["rubric"]=strings();fields["minimumWords"]=integer();fields["maximumWords"]=integer()}
            }
            obj(fields)
        }
        return obj(linkedMapOf(
            "version" to buildJsonObject {put("type","integer");put("enum",JsonArray(listOf(JsonPrimitive(1))))},
            "title" to string(),
            "items" to array(buildJsonObject {put("anyOf",JsonArray(variants))}),
        ))
    }
    /** Narrow, unambiguous wire aliases; legacy version-one responses still decode unchanged. */
    fun canonical(root:JsonObject):JsonObject {
        val items=root["items"] as? JsonArray ?: return root
        val converted=items.map {element->
            val original=element as? JsonObject ?: error("Generated question must be an object")
            val values=original.toMutableMap();val type=original["type"]?.jsonPrimitive?.content ?: "SINGLE"
            original["correctIndex"]?.let {value->
                require(type=="SINGLE" && "correct" !in original){"Conflicting generated answer representations"}
                val index=value.jsonPrimitive.intOrNull;require(!value.jsonPrimitive.isString && index!=null && index in 0..11){"Invalid generated answer index"}
                values.remove("correctIndex");values["correct"]=JsonArray(listOf(JsonPrimitive(index)))
            }
            original["truth"]?.let {value->
                require(type=="TRUE_FALSE" && listOf("options","correct","correctIndex").none {it in original}){"Conflicting generated true/false representations"}
                val truth=value.jsonPrimitive.booleanOrNull;require(!value.jsonPrimitive.isString && truth!=null){"Generated truth must be a boolean"}
                values.remove("truth");values["options"]=JsonArray(listOf(JsonPrimitive("True"),JsonPrimitive("False")));values["correct"]=JsonArray(listOf(JsonPrimitive(if(truth)0 else 1)))
            }
            if("context" in original){
                require(listOf("passageKind","passageTitle","passageText").none {it in original}){"Conflicting generated passage representations"}
                values.remove("context")
                val context=original.getValue("context")
                if(context!=JsonNull){
                    val obj=context as? JsonObject ?: error("Invalid generated passage")
                    require(obj.keys==setOf("kind","title","text")){"Invalid generated passage fields"}
                    val kind=obj.getValue("kind").jsonPrimitive.content;require(kind in setOf("PASSAGE","CASE")){"Unsupported passage type"}
                    values["passageKind"]=JsonPrimitive(kind);values["passageTitle"]=obj.getValue("title");values["passageText"]=obj.getValue("text")
                }
            }
            JsonObject(values)
        }
        return JsonObject(root+("items" to JsonArray(converted)))
    }
}
