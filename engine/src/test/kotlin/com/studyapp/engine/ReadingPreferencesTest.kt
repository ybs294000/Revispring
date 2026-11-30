package com.studyapp.engine

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.encodeToString

class ReadingPreferencesTest {
    @Test fun readingBoundsAndBackwardCompatibleDefaults(){
        ReadingPreferences().validate()
        for(bad in listOf(ReadingPreferences(fontSp=13),ReadingPreferences(fontSp=31),ReadingPreferences(lineHeightPercent=119),ReadingPreferences(lineHeightPercent=221),ReadingPreferences(widthDp=359),ReadingPreferences(widthDp=1001)))assertThrows(IllegalArgumentException::class.java){bad.validate()}
        val legacy=Portability.json.decodeFromString<Preferences>("{\"theme\":\"DARK\"}")
        assertEquals(ReadingPreferences(),legacy.reading);assertFalse(legacy.amoled);assertNull(legacy.customAccent)
        val preferences=legacy.copy(reading=ReadingPreferences(24,190,true,600),customAccent="#fF0022",amoled=true)
        preferences.validate();assertEquals(preferences,Portability.json.decodeFromString<Preferences>(Portability.json.encodeToString(preferences)))
    }
    @Test fun arbitraryAccentsRetainReadableControlsAndLinks(){
        for(color in listOf(0,0xffffff,0xff0000,0x00ff00,0x0000ff,0x808080,0xfffefc,0x010304)){
            assertTrue(StudyAccent.contrast(color,StudyAccent.onColor(color))>=4.5)
            for(surface in listOf(0,0xffffff,0x10141b,0xf8f9f4))assertTrue(StudyAccent.contrast(StudyAccent.onSurface(color,surface),surface)>=4.5)
        }
        assertEquals(0xff00aa,StudyAccent.parse("#FF00aa"))
        for(bad in listOf("red","#fff","#00000000","#123456;","#<script>"," #112233"))assertThrows(IllegalArgumentException::class.java){StudyAccent.parse(bad)}
        assertThrows(IllegalArgumentException::class.java){Preferences(customAccent="#fff").validate()}
    }
    @Test fun richReaderSupportsOnlyBoundedTypography(){
        val style=RichDocumentStyle(fontSize=24f,lineHeight=1.9f,serif=true)
        val html=RichDocument.html("A $"+"x^2$",style,"reading-test")
        assertTrue(html.contains("font-family:Georgia,serif"));assertTrue(html.contains("line-height:1.9"));assertTrue(html.contains("font-size:24.0px"))
        for(value in listOf(Float.NaN,Float.POSITIVE_INFINITY,1.19f,2.21f))assertThrows(IllegalArgumentException::class.java){style.copy(lineHeight=value).validate()}
    }
}
