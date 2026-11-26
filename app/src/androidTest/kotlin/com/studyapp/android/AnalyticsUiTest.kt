package com.studyapp.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ReminderDependencies
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class AnalyticsUiTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    private val context get()=ApplicationProvider.getApplicationContext<android.content.Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    @Before fun setup(): Unit = runBlocking(Dispatchers.IO) {
        deps.database().clearAllTables();EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences()}
        deps.repository().save(Subject("subject","Science"));deps.content().save(Note("note","subject",title="Cells",markdown="Read"))
        val now=System.currentTimeMillis();deps.content().rate("note",Rating.AGAIN,"",false,null,newId(),Preferences(),now-1000);deps.content().rate("note",Rating.GOOD,"",false,null,newId(),Preferences(),now)
    }
    private fun click(label: String) {
        val matcher=hasText(label) and hasClickAction()
        if(rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty())rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(matcher)
        rule.onNode(matcher).performClick()
    }
    @Test fun insightsShowSelfRatingsHonestlyAndDaySelectionSurvivesRecreation() {
        rule.waitUntil(30000){rule.onAllNodesWithText("Science").fetchSemanticsNodes().isNotEmpty()}
        click("Settings");click("Learning insights")
        rule.waitUntil(30000){rule.onAllNodesWithText("Study calendar").fetchSemanticsNodes().isNotEmpty()}
        click("Previous day");val yesterday=java.time.LocalDate.now().minusDays(1).toString()
        rule.onNodeWithText("Selected day: $yesterday").assertExists();rule.activityRule.scenario.recreate();rule.waitUntil(30000) { rule.onAllNodesWithText("Selected day: $yesterday").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Self-rated recall: 50% (2 reviews)"))
        rule.onNodeWithText("Self-rated recall: 50% (2 reviews)").assertIsDisplayed()
        rule.onNodeWithText("Quiz accuracy: No evidence (0 answered)").assertExists()
    }
}
