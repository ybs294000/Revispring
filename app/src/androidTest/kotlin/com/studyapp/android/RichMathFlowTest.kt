package com.studyapp.android

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.android.core.ui.RichWebView
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class RichMathFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig(testTimeout = 3.minutes))
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val deps get() = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), TestDependencies::class.java)
    private val settings get() = EntryPointAccessors.fromApplication(ApplicationProvider.getApplicationContext(), ReminderDependencies::class.java).settings()
    private var originalScale = "1.0"
    private val question = Question(id = "math-question", type = QuestionType.MULTIPLE, prompt = "What is the determinant?\n\n\\[\\begin{bmatrix}1&2\\\\3&4\\end{bmatrix}\\]", options = listOf(Option("minus-two", "First expression \\(-2\\)"), Option("two", "Second expression \\(2\\)")), correctIds = setOf("minus-two"), hint = "Use \\(ad-bc\\).", explanation = "\\[\\det A = 1\\cdot4-2\\cdot3=-2\\]")
    @Before fun setup() {
        originalScale = shell("settings get system font_scale")
        runBlocking(Dispatchers.IO) {
            deps.database().clearAllTables(); settings.update { Preferences(theme = ThemeMode.LIGHT) }
            deps.repository().save(Subject("math-subject", "Mathematics"))
            deps.repository().save(Quiz(id = "math-quiz", subjectId = "math-subject", title = "Matrix practice", questions = listOf(question)))
            deps.content().save(Deck(id = "math-deck", subjectId = "math-subject", title = "Formula cards", cards = listOf(Flashcard("math-card", "Water \\(\\ce{H2O}\\)", "\\[\\begin{aligned}a&=b+c\\\\d&=e+f\\end{aligned}\\]"))))
        }
        waitFor("Mathematics")
    }
    @After fun restore() {
        shell("settings put system font_scale ${originalScale.toFloatOrNull() ?: 1f}")
        rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    private fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
    private fun waitFor(text: String) { rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun click(text: String) {
        val matcher = hasText(text) and hasClickAction()
        if (rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
            rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(matcher)
        }
        rule.waitUntil("Clickable control: $text", 20_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(matcher).performSemanticsAction(SemanticsActions.OnClick) { it() }
    }
    @SuppressLint("PrivateApi") // Test-only root discovery on API26, before WindowInspector existed.
    private fun views(): List<RichWebView> {
        val result = mutableListOf<RichWebView>()
        rule.runOnUiThread {
            val roots: List<View> = if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else {
                val owner = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
                val field = owner.javaClass.getDeclaredField("mViews").apply { isAccessible = true }
                @Suppress("UNCHECKED_CAST")
                (field.get(owner) as List<View>).toList()
            }
            fun collect(view: View) {
                if (view is RichWebView && view.isAttachedToWindow) result += view
                if (view is ViewGroup) repeat(view.childCount) { collect(view.getChildAt(it)) }
            }
            roots.filter { it.hasWindowFocus() }.forEach(::collect)
        }
        return result
    }
    private fun evaluate(view: RichWebView, script: String): String {
        val result = AtomicReference<String>()
        val latch = CountDownLatch(1)
        rule.runOnUiThread { view.evaluateJavascript(script) { result.set(it); latch.countDown() } }
        assertTrue("Javascript evaluation timed out", latch.await(10, TimeUnit.SECONDS))
        return result.get()
    }
    private fun findRich(fragment: String): RichWebView? {
        val quoted = Portability.json.encodeToString(kotlinx.serialization.serializer<String>(), fragment)
        return views().firstOrNull { evaluate(it, "document.body && document.body.getAttribute('data-render-ready')==='true' && document.body.textContent.includes($quoted) && (!document.fonts || document.fonts.status==='loaded')") == "true" }
    }
    private fun waitRich(fragment: String): RichWebView {
        var result: RichWebView? = null
        rule.waitUntil(30_000) { result = findRich(fragment); result != null }
        return result!!
    }
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureRichScreenshots") != "true") return
        if (Build.VERSION.SDK_INT < 37 && name != "rich-maths-sky-light.png") return
        rule.waitForIdle()
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("Screenshot unavailable")
        try { PlatformTestStorageRegistry.getInstance().openOutputFile(name).use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
        finally { bitmap.recycle() }

    }
    @Test fun mathsOptionPhysicalTapSurvivesRecreationAndGradesHistoricalSnapshot() {
        click("Mathematics"); click("Matrix practice"); click("Start quiz")
        val prompt = waitRich("determinant")
        assertEquals("1", evaluate(prompt, "document.querySelectorAll('.katex').length"))
        waitRich("First expression"); waitRich("Second expression")
        val light = evaluate(prompt, "getComputedStyle(document.documentElement).color")
        capture("rich-maths-sky-light.png")
        runBlocking { settings.update { it.copy(theme = ThemeMode.DARK, palette = ColorPalette.FOREST) } }
        rule.waitUntil(20_000) { findRich("determinant")?.let { evaluate(it, "getComputedStyle(document.documentElement).color") != light } == true }
        waitRich("First expression"); capture("rich-maths-forest-dark.png")
        rule.onNodeWithContentDescription("Answer option 1").assertIsNotSelected()
        val option = waitRich("First expression")
        val rect = Rect()
        rule.runOnUiThread { assertTrue(option.getGlobalVisibleRect(rect)) }
        val down = SystemClock.uptimeMillis()
        MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, rect.exactCenterX(), rect.exactCenterY(), 0).also { instrumentation.sendPointerSync(it); it.recycle() }
        MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, rect.exactCenterX(), rect.exactCenterY(), 0).also { instrumentation.sendPointerSync(it); it.recycle() }
        waitFor("Clear answer")
        rule.onNodeWithContentDescription("Answer option 1").assertIsSelected()
        rule.activityRule.scenario.recreate(); waitFor("Clear answer"); waitRich("First expression")
        click("Finish quiz"); click("Confirm"); waitFor("Quiz complete")
        val completed = runBlocking { deps.repository().snapshot().attempts.single() }
        assertEquals(setOf("minus-two"), completed.answers[question.id]!!.selected)
        assertEquals(1, Grading.result(completed).correct)
        assertEquals(question.prompt, completed.questions.single().prompt)
        runBlocking { deps.repository().deleteQuiz("math-quiz") }
        rule.activityRule.scenario.recreate(); waitFor("Quiz complete")
        rule.onNodeWithText("Answer review").performScrollTo()
        waitRich("determinant")
        assertEquals(question, runBlocking { deps.repository().snapshot().attempts.single().questions.single() })
    }
    @Test fun cardMathPreviewRetainsDraftAtLargeTextInLandscape() {
        shell("settings put system font_scale 2.0"); rule.activityRule.scenario.recreate()
        rule.waitUntil(15_000) { rule.activity.resources.configuration.fontScale >= 1.9f }
        click("Mathematics"); click("Flashcards"); click("Formula cards")
        // Large fonts place the first card below the collection controls in the lazy list.
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Edit") and hasClickAction())
        click("Edit")
        rule.onNode(hasSetTextAction() and hasText("Front")).performScrollTo().performTextReplacement("Draft water \\(H_2O\\)")
        rule.onNodeWithText("Preview content").performScrollTo(); click("Preview content"); waitFor("Card preview")
        rule.activityRule.scenario.recreate(); waitFor("Card preview")
        rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        rule.waitUntil(15_000) { rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        waitFor("Card preview")
        rule.onNode(hasText("Front") and hasAnyAncestor(isDialog()), useUnmergedTree = true).performScrollTo()
        val front = waitRich("Draft water")
        rule.runOnUiThread { assertTrue(front.settings.textZoom >= 190) }
        rule.onNode(hasScrollToNodeAction() and hasAnyAncestor(isDialog())).performScrollToNode(hasText("Back"))
        val previewBack = waitRich("e+f")
        rule.waitUntil(10_000) { evaluate(previewBack, "document.documentElement.scrollHeight <= innerHeight + 1") == "true" }
        capture("rich-card-large-landscape.png")
        click("Done")
        rule.onNode(hasSetTextAction() and hasText("Front")).assert(hasText("Draft water \\(H_2O\\)"))
        rule.onNodeWithText("Save").performScrollTo(); click("Save"); waitFor("Add card")
        assertEquals("Draft water \\(H_2O\\)", runBlocking { deps.repository().snapshot().decks.single().cards.single().front })
        click("Practice all"); waitRich("Draft water"); click("Reveal answer")
        val answer = waitRich("e+f")
        assertEquals("1", evaluate(answer, "document.querySelectorAll('.katex').length"))
        assertEquals("0", evaluate(answer, "document.querySelectorAll('.math-error').length"))
        rule.waitUntil(10_000) { evaluate(answer, "document.documentElement.scrollHeight <= innerHeight + 1") == "true" }
        rule.onNodeWithText("Good · practice").performScrollTo(); click("Good · practice"); waitFor("Session complete")
        val event = runBlocking { deps.repository().snapshot().learningEvents.single() }
        assertEquals("Draft water \\(H_2O\\)", event.snapshot.prompt)
        assertTrue(event.snapshot.answer.contains("aligned"))

    }
}
