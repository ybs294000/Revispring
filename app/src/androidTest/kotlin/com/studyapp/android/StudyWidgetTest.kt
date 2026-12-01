package com.studyapp.android

import android.appwidget.*
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.view.*
import android.widget.*
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.studyapp.android.core.*
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

/** Real AppWidgetService binding on the disposable debug emulators; no launcher/data access on owner phones. */
@RunWith(AndroidJUnit4::class) class StudyWidgetTest {
    @get:Rule val rule=ActivityScenarioRule(MainActivity::class.java)
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val deps get()=EntryPointAccessors.fromApplication(context,TestDependencies::class.java)
    private val widgets get()=EntryPointAccessors.fromApplication(context,StudyWidgetDependencies::class.java).widgets()
    private lateinit var host:AppWidgetHost;private lateinit var view:AppWidgetHostView;private var id=0
    private val automation get()=InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {it.readBytes().toString(Charsets.UTF_8)}
    private suspend fun main(block:()->Unit)=withContext(Dispatchers.Main){block()}
    private suspend fun waitFor(condition:()->Boolean){withTimeout(30000){while(!condition())delay(25)}}
    private suspend fun text():String {var text="";main {text=view.findViewById<TextView>(R.id.study_widget_status)?.text?.toString().orEmpty()};return text}
    private suspend fun waitText(prefix:String){withTimeout(30000){while(!text().startsWith(prefix))delay(25)}}
    @Before fun bind():Unit=runBlocking {
        check(BuildConfig.DEBUG && context.packageName=="com.studyapp.android.debug" && shell("getprop ro.kernel.qemu").trim()=="1")
        withContext(Dispatchers.IO){
            deps.editors().resetForTests();deps.database().clearAllTables()
            EntryPointAccessors.fromApplication(context,ReminderDependencies::class.java).settings().update {Preferences()}
            deps.repository().save(Subject("widget-subject","Private subject name"));deps.content().save(Note("widget-note","widget-subject",title="Private note title",markdown="Private answer text"),100)
            deps.content().updatePlan(LocalDate.now().toString()){it.copy(tasks=listOf(PlanTask("widget-task","Private task title",subjectId="widget-subject")))}
        }
        widgets.counts(false);waitFor {widgets.options.value.loaded && !widgets.options.value.showCounts}
        shell("appwidget grantbind --package com.studyapp.android.debug --user ${shell("am get-current-user").trim().toInt()}")
        val manager=AppWidgetManager.getInstance(context)
        main {host=AppWidgetHost(context,0x525350);host.deleteHost();id=host.allocateAppWidgetId()}
        assertTrue("Emulator shell grant must allow an actual widget binding",manager.bindAppWidgetIdIfAllowed(id,ComponentName(context,StudyWidget::class.java)))
        val info=requireNotNull(manager.getAppWidgetInfo(id));assertEquals(ComponentName(context,StudyWidget::class.java),info.provider)
        rule.scenario.onActivity {activity->
            host.startListening();view=host.createView(activity,id,info)
            val density=activity.resources.displayMetrics.density
            val frame=FrameLayout(activity).apply {setBackgroundColor(Color.LTGRAY);addView(view,FrameLayout.LayoutParams((260*density).toInt(),(180*density).toInt(),Gravity.CENTER))}
            activity.setContentView(frame)
        }
        assertTrue(widgets.refreshNow());waitText("Review queue")
        // The initial host layout already has the private status text. Wait for
        // AppWidgetService to apply the actual PendingIntent click bindings too.
        withTimeout(30000){
            var bound=false
            while(!bound){
                main {bound=listOf(R.id.study_widget_review,R.id.study_widget_today).all {view.findViewById<View>(it)?.hasOnClickListeners()==true}}
                if(!bound)delay(25)
            }
        }
    }
    @After fun unbind(){
        if(::host.isInitialized)InstrumentationRegistry.getInstrumentation().runOnMainSync {host.stopListening();host.deleteHost()}
        if(BuildConfig.DEBUG && context.packageName=="com.studyapp.android.debug")shell("appwidget revokebind --package com.studyapp.android.debug --user ${shell("am get-current-user").trim().toInt()}")
    }
    @Test fun boundWidgetDefaultsToPrivateAndRefreshesExactOptInCounts():Unit=runBlocking {
        assertFalse(text().contains("Private"));assertFalse(text().contains("Reviews:"))
        widgets.counts(true);waitFor {widgets.options.value.showCounts};assertTrue(widgets.refreshNow());waitText("Reviews: 1 · Tasks: 1")
        assertFalse(text().contains("Private subject") || text().contains("Private answer"));PhaseSixScreenshots.capture("phase6-widget-bound.png")
        widgets.counts(false);waitFor {!widgets.options.value.showCounts};assertTrue(widgets.refreshNow());waitText("Review queue")
    }
    @Test fun optingOutWhileRoomIsBlockedWithholdsTheOlderComputation():Unit=runBlocking {
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val scope=CoroutineScope(Dispatchers.IO+SupervisorJob())
        val blocker=scope.launch {deps.database().withTransaction {entered.complete(Unit);release.await()}}
        try{
            withTimeout(10000){entered.await()};widgets.counts(true);waitFor {widgets.options.value.showCounts}
            widgets.counts(false);waitFor {!widgets.options.value.showCounts};waitText("Review queue")
            release.complete(Unit);assertTrue(widgets.refreshNow());waitText("Review queue");assertFalse(text().contains("Reviews:"))
        }finally{release.complete(Unit);blocker.join();scope.cancel()}
    }
    @Test fun malformedStoredContentFailsClosedAndCanBeRefreshedAfterRepair():Unit=runBlocking {
        withContext(Dispatchers.IO){deps.database().contentDao().put(NoteRow("widget-bad","widget-subject","invalid-json"))}
        try{widgets.counts(true);waitFor {widgets.options.value.showCounts};withTimeout(30000){while(widgets.refreshNow())delay(25)};waitText("Open the app to refresh");assertFalse(text().contains("Private"))}
        finally{withContext(Dispatchers.IO){deps.database().contentDao().deleteNote("widget-bad")}}
        assertTrue(widgets.refreshNow());waitText("Reviews: 1 · Tasks: 1")
    }
    @Test fun boundWidgetActionsOpenOwnedReviewAndTodayScreens():Unit=runBlocking {
        for((buttonId,extra,heading) in listOf(Triple(R.id.study_widget_review,"open_revision","A little revision"),Triple(R.id.study_widget_today,"open_today",LocalDate.now().toString()))){
            var launched:MainActivity?=null
            try{
                main {assertTrue(view.findViewById<View>(buttonId).performClick())}
                withTimeout(30000){while(launched==null){main {launched=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().find {it.intent.getBooleanExtra(extra,false)}};delay(25)}}
                withTimeout(30000){while(NativeAccessibility.find(automation,heading)==null)delay(25)}
                assertEquals(context.packageName,automation.rootInActiveWindow?.packageName?.toString())
            }finally{main {launched?.finish()}}
        }
    }
    @Test fun actualShortcutEntriesAndNightLargeFontRemoteViewsKeepNativeControls():Unit=runBlocking {
        assertTrue(StudyShortcuts.update(context))
        val shortcuts=context.getSystemService(android.content.pm.ShortcutManager::class.java).dynamicShortcuts
        assertEquals(setOf("review","today"),shortcuts.map {it.id}.toSet())
        shortcuts.forEach {shortcut->val intent=requireNotNull(shortcut.intents).single();assertEquals(ComponentName(context,MainActivity::class.java),intent.component);assertTrue(intent.getBooleanExtra(if(shortcut.id=="review")"open_revision" else "open_today",false))}
        main {
            val configuration=Configuration(context.resources.configuration).apply {fontScale=2f;uiMode=(uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES}
            val large=context.createConfigurationContext(configuration)
            val rendered=StudyWidgetViews.create(large,StudyQuickSummary(1,1,30,1,false,System.currentTimeMillis())).apply(large,FrameLayout(large))
            val density=large.resources.displayMetrics.density;val width=(260*density).toInt();val height=(180*density).toInt()
            rendered.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));rendered.layout(0,0,width,height)
            val status=rendered.findViewById<TextView>(R.id.study_widget_status)
            assertTrue(status.resources.configuration.fontScale>=2f);assertEquals(Configuration.UI_MODE_NIGHT_YES,status.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK);assertTrue(status.text.toString().startsWith("Reviews: 1"))
            for(control in listOf(R.id.study_widget_review,R.id.study_widget_today,R.id.study_widget_refresh)){
                val button=rendered.findViewById<View>(control);assertTrue(button.isClickable);assertTrue(button.height>=48*density-1)
                var top=0;var cursor:View=button;while(cursor!==rendered){top+=cursor.top;cursor=cursor.parent as? View ?: error("Control left its widget root")};assertTrue("Widget controls exceed the measured host",top+button.height<=height)
            }
        }
    }
}
