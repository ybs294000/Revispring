package com.studyapp.android

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.core.StudyTheme
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

@RunWith(AndroidJUnit4::class) class StudyLifeUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout=3.minutes))
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val settings get()=EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings()
    @Before fun reset()=runBlocking(Dispatchers.IO){deps.editors().resetForTests();deps.database().clearAllTables();settings.update {Preferences()};deps.repository().save(Subject("reading-subject","Reading science"));deps.content().save(Note("reading-note","reading-subject",title="A clear page",markdown="# A small idea\n\nRecall first. Check the answer afterwards."),100)}
    private fun click(text:String){val match=hasText(text) and hasClickAction() and !hasSetTextAction();rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};runCatching {rule.onNode(match).performScrollTo()};rule.onNode(match).performSemanticsAction(SemanticsActions.OnClick){it()}}
    private fun waitText(text:String){rule.waitUntil(30000){if(rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))};rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}}
    private fun input(label:String,text:String){val match=hasText(label) and hasSetTextAction();rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};rule.onNode(match).performScrollTo().performTextReplacement(text)}
    private fun recreate(){val old=rule.activity;rule.runOnUiThread {old.recreate()};rule.waitUntil(30000){var ready=false;rule.runOnUiThread {ready=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any {it is MainActivity && it!==old}};ready}}
    @Test fun accentValidationTypographyAndFocusReadingSurviveRecreation(){
        waitText("Reading science");click("Settings");click("Reading, accent & AMOLED");input("Accent color (#RRGGBB)","bad");click("Apply accent");waitText("Enter a color as #RRGGBB, or leave it blank.")
        input("Accent color (#RRGGBB)","#FFFFFF");click("Apply accent");click("Larger reading text");rule.onNodeWithContentDescription("Serif reading font").performScrollTo().performClick();recreate();waitText("Text size · 19 sp")
        click("Back");click("Library");click("Reading science");click("Notes");click("A clear page");click("Focus reading");waitText("Exit focus reading");rule.onAllNodes(hasText("Edit") and hasAnyAncestor(isDialog())).assertCountEquals(0);recreate();waitText("Exit focus reading");waitText("Recall first. Check the answer afterwards.");PhaseSixScreenshots.capture("phase6-focus-reading.png");click("Exit focus reading");waitText("Edit")
        val p=runBlocking {settings.preferences.first()};assertEquals(19,p.reading.fontSp);assertTrue(p.reading.serif);assertEquals("#FFFFFF",p.customAccent)
    }
    @Test fun optionalTourAddsIndependentExamplesWithoutCompletingActivity(){
        waitText("Quick tour & examples");click("Quick tour & examples");click("Add sample study library");click("Add examples");rule.waitUntil(30000){runBlocking(Dispatchers.IO){deps.repository().snapshot().subjects.any {it.name=="Explore Revispring"}}}
        val p=runBlocking(Dispatchers.IO){deps.repository().snapshot()};assertEquals(8,p.quizzes.single().questions.size);assertTrue(p.attempts.isEmpty() && p.learningEvents.isEmpty());assertTrue(p.notes.size>=4);click("Ready to study");waitText("Explore Revispring");recreate();rule.onAllNodesWithText("Quick tour & examples").assertCountEquals(0)
    }
    @Test fun goalsValidateAndCalendarOpensItsSavedDayPlan(){
        waitText("Reading science");click("Settings");click("Study goals & achievements");input("Daily recall reviews","0");click("Save goals");waitText("Choose 1–500 daily reviews, 1–1,440 daily focus minutes, 1–10,080 weekly focus minutes and 1–7 active days.")
        input("Daily recall reviews","12");input("Daily focus minutes","30");input("Weekly focus minutes","180");input("Weekly active days","3");click("Save goals");recreate();waitText("Study goals");run {val match=hasContentDescription("Show study achievements");rule.waitUntil(30000){if(rule.onAllNodes(match).fetchSemanticsNodes().isEmpty())runCatching {rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(match)};rule.onAllNodes(match).fetchSemanticsNodes().isNotEmpty()};rule.onNode(match).performScrollTo().assertIsDisplayed().performClick()};waitText("Achievements");click("Back");click("Study calendar");waitText("This month");click("Previous month");click("This month")
        val today=java.time.LocalDate.now();click(today.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))+" · Today");click("Open day plan");waitText("Your study plan");rule.onNodeWithText(today.toString(),substring=true).assertIsDisplayed();val p=runBlocking {settings.preferences.first()};assertEquals(StudyGoals(12,180,3),p.goals);assertEquals(30,p.dailyFocusMinutes);assertTrue(p.showAchievements)
    }
    @Test fun customAccentsAndAmoledAreAppliedToTheActualComposeTheme(){
        var scheme:ColorScheme?=null
        rule.runOnUiThread {rule.activity.setContent {StudyTheme(ThemeMode.DARK,ColorPalette.SKY,true,"#010101"){val colors=MaterialTheme.colorScheme;SideEffect {scheme=colors};Surface {Text("Theme probe")}}}}
        waitText("Theme probe");val colors=requireNotNull(scheme);assertEquals(Color.Black,colors.background);assertEquals(Color.Black,colors.surface)
        assertTrue(StudyAccent.contrast(colors.primary.toArgb() and 0xffffff,colors.surface.toArgb() and 0xffffff)>=4.5)
        assertTrue(StudyAccent.contrast(colors.primary.toArgb() and 0xffffff,colors.onPrimary.toArgb() and 0xffffff)>=4.5)
    }
    @Test fun navigationBarBackgroundFollowsExplicitThemeAcrossLightDarkChanges(){
        for(mode in listOf(ThemeMode.DARK,ThemeMode.LIGHT,ThemeMode.DARK)){
            runBlocking(Dispatchers.IO){settings.update {it.copy(theme=mode,onboardingComplete=true)}}
            val light=mode==ThemeMode.LIGHT
            rule.waitUntil(30000){var ready=false;rule.runOnUiThread {
                ready=androidx.core.view.WindowCompat.getInsetsController(rule.activity.window,rule.activity.window.decorView).isAppearanceLightNavigationBars==light
            };ready}
            rule.waitForIdle()
            var bottom=0
            rule.runOnUiThread {bottom=androidx.core.view.ViewCompat.getRootWindowInsets(rule.activity.window.decorView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0}
            assertTrue("A visible emulator navigation bar is required",bottom>0)
            val bitmap=requireNotNull(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            try {
                val luminance=mutableListOf<Double>()
                for(y in bitmap.height-bottom+2 until bitmap.height-2 step 3)for(x in 2 until bitmap.width-2 step 5)
                    luminance+=androidx.core.graphics.ColorUtils.calculateLuminance(bitmap.getPixel(x,y))
                luminance.sort();val median=luminance[luminance.size/2]
                assertTrue("Navigation background does not follow $mode (median luminance $median)",if(light)median>.6 else median<.15)
            }finally {bitmap.recycle()}
        }
    }
}
