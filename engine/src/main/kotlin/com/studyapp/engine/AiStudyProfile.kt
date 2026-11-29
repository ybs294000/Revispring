package com.studyapp.engine

import kotlinx.serialization.Serializable

/** User-authored preferences, not inferred history or provider-side memory. */
@Serializable data class AiStudyProfile(
    val level:String="",val course:String="",val exam:String="",val language:String="",val style:String="",val goals:String="",val instructions:String="",
){
    fun validate(){
        require(level.length<=100 && course.length<=300 && exam.length<=300 && language.length<=100 && style.length<=500 && goals.length<=1000 && instructions.length<=1500){"One or more study-profile fields exceed their limits"}
        listOf(level,course,exam,language,style,goals,instructions).forEach(TextEdits::checkText)
    }
    fun text():String {validate();return listOf("Learning level" to level,"Course" to course,"Exam" to exam,"Preferred language" to language,"Explanation style" to style,"Study goals" to goals,"Custom preferences" to instructions).filter {it.second.isNotBlank()}.joinToString("\n"){"${it.first}: ${it.second}"}}
}
