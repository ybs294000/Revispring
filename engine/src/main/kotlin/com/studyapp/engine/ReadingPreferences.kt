package com.studyapp.engine

import kotlinx.serialization.Serializable
import kotlin.math.pow

@Serializable data class ReadingPreferences(
    val fontSp:Int=18,
    val lineHeightPercent:Int=155,
    val serif:Boolean=false,
    val widthDp:Int=720,
) {
    fun validate(){
        require(fontSp in 14..30){"Reading text size must be 14–30 sp"}
        require(lineHeightPercent in 120..220){"Reading line spacing must be 120–220%"}
        require(widthDp in 360..1000){"Reading width must be 360–1,000 dp"}
    }
}

/** Color inputs never enter CSS directly. Keep button text at WCAG AA contrast. */
object StudyAccent {
    fun parse(value:String):Int {
        require(Regex("#[0-9a-fA-F]{6}").matches(value)){"Enter a color as #RRGGBB"}
        return value.substring(1).toInt(16)
    }
    fun luminance(rgb:Int):Double {
        fun channel(shift:Int):Double {val c=((rgb shr shift) and 255)/255.0;return if(c<=0.04045)c/12.92 else ((c+0.055)/1.055).pow(2.4)}
        return .2126*channel(16)+.7152*channel(8)+.0722*channel(0)
    }
    fun contrast(a:Int,b:Int):Double {val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+.05)/(minOf(x,y)+.05)}
    fun onColor(rgb:Int):Int=if(contrast(rgb,0)>=contrast(rgb,0xffffff))0 else 0xffffff
    /** Darken/lighten a link accent until it also contrasts with the actual surface. */
    fun onSurface(rgb:Int,surface:Int):Int {
        if(contrast(rgb,surface)>=4.5)return rgb
        val target=onColor(surface)
        for(step in 1..100){
            fun mix(shift:Int):Int {val a=(rgb shr shift) and 255;val b=(target shr shift) and 255;return (a+(b-a)*step/100) shl shift}
            val candidate=mix(16) or mix(8) or mix(0)
            if(contrast(candidate,surface)>=4.5)return candidate
        }
        return target
    }
}
