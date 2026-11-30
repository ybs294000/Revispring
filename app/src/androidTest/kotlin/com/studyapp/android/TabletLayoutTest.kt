package com.studyapp.android

import android.content.Context
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** Read the real accessibility window across display recreation, without retaining old Compose roots. */
@RunWith(AndroidJUnit4::class) class TabletLayoutTest {
    @get:Rule val rule=ActivityScenarioRule(MainActivity::class.java)
    private val automation get()=InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {it.readBytes().toString(Charsets.UTF_8)}
    private fun node(text:String):AccessibilityNodeInfo {
        val deadline=SystemClock.elapsedRealtime()+30000
        do {
            NativeAccessibility.find(automation,text)?.let {return it}
            Thread.sleep(50)
        }while(SystemClock.elapsedRealtime()<deadline)
        error("Visible accessibility control unavailable: $text")
    }
    private fun click(text:String){
        var target=node(text)
        repeat(6){if(target.isClickable){assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK));return};target=target.parent ?: error("No clickable parent for $text")}
        error("No clickable control for $text")
    }
    @Test fun realWideWindowUsesARailAndLargeFontsKeepCompactNavigation(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        check(BuildConfig.DEBUG && context.packageName=="com.studyapp.android.debug" && shell("getprop ro.kernel.qemu").trim()=="1")
        runBlocking(Dispatchers.IO){
            val deps=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
            deps.editors().resetForTests();deps.database().clearAllTables()
            EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences(onboardingComplete=true)}
            deps.repository().save(Subject("tablet-subject","Reading science"))
        }
        val sizes=shell("wm size");val densities=shell("wm density");val font=shell("settings get system font_scale").trim()
        File(context.cacheDir,"tablet-test-original-display.txt").writeText("$sizes\n$densities\nfont=$font")
        fun restoreOverride(text:String,kind:String){val old=Regex("Override (?:size|density): ([0-9x]+)").find(text)?.groupValues?.get(1);shell("wm $kind ${old ?: "reset"}")}
        try {
            shell("wm size 1600x1000");shell("wm density 160");shell("settings put system font_scale 1.0")
            node("Reading science")
            val library=Rect();val settings=Rect()
            node("Library").getBoundsInScreen(library);node("Settings").getBoundsInScreen(settings)
            assertTrue("Wide navigation should be vertical",abs(library.left-settings.left)<8 && settings.top>library.bottom)
            PhaseSixScreenshots.capture("phase6-tablet-navigation.png")
            shell("settings put system font_scale 2.0")
            click("Navigate · Library");click("Settings");node("Make it yours")
            rule.scenario.onActivity {assertTrue(it.resources.configuration.fontScale>=2f)}
            PhaseSixScreenshots.capture("phase6-tablet-large-font.png")
        }finally {
            restoreOverride(sizes,"size");restoreOverride(densities,"density")
            if(font=="null" || font.isBlank())shell("settings delete system font_scale")else {require(font.matches(Regex("[0-9.]+")));shell("settings put system font_scale $font")}
        }
    }
}
