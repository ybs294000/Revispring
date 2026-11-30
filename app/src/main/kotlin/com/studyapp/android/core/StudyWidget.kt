package com.studyapp.android.core

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.*
import com.studyapp.android.MainActivity
import com.studyapp.android.R
import com.studyapp.android.data.*
import com.studyapp.engine.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private val Context.widgetDataStore by preferencesDataStore("study_widget_options")
data class StudyWidgetOptions(val loaded:Boolean=false,val showCounts:Boolean=false,val error:Boolean=false)
@EntryPoint @InstallIn(SingletonComponent::class) interface StudyWidgetDependencies {fun widgets():StudyWidgetController}

/** Device-only widget privacy settings. No titles, answers, account data or keys reach the launcher. */
@Singleton class StudyWidgetController @Inject constructor(@ApplicationContext private val context:Context,private val repository:StudyRepository,private val settings:SettingsRepository){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val mutex=Mutex()
    private val optionWrites=Mutex()
    private val optionGeneration=java.util.concurrent.atomic.AtomicLong()
    private val show=booleanPreferencesKey("show_counts")
    @Volatile private var explicitVisible:Boolean?=null
    val error=MutableStateFlow<String?>(null)
    val options=context.widgetDataStore.data.map {StudyWidgetOptions(true,it[show]==true)}.catch {emit(StudyWidgetOptions(true,error=true))}.stateIn(scope,SharingStarted.Eagerly,StudyWidgetOptions())
    fun counts(enabled:Boolean){
        val generation=optionGeneration.incrementAndGet()
        // Withholding details does not wait behind an older write or library calculation.
        if(!enabled){explicitVisible=false;StudyWidgetViews.generic(context)}
        scope.launch {
            try {
                optionWrites.withLock {
                    if(generation!=optionGeneration.get())return@withLock
                    context.widgetDataStore.edit {it[show]=enabled}
                    if(generation==optionGeneration.get()){explicitVisible=enabled;error.value=null}
                }
                refreshNow()
            }catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){
                if(generation==optionGeneration.get()){error.value="Widget options could not be saved. Details are withheld for this session.";explicitVisible=false;StudyWidgetViews.generic(context,unavailable=true)}
            }
        }
    }
    fun refresh(){StudyWidgetWork.enqueue(context)}
    suspend fun refreshNow():Boolean=mutex.withLock {
        val manager=AppWidgetManager.getInstance(context);val ids=manager.getAppWidgetIds(ComponentName(context,StudyWidget::class.java))
        if(ids.isEmpty())return@withLock true
        try{
            val hideDetails=context.widgetDataStore.data.first()[show]!=true
            if(hideDetails || explicitVisible==false){StudyWidgetViews.generic(context);return@withLock true}
            val p=settings.preferences.first();val now=System.currentTimeMillis();val zone=ZoneId.systemDefault()
            val summary=StudyQuickSummaries.create(repository.snapshot(),p,now,zone)
            // An opt-out while Room was busy must withhold the finished result too.
            val latest=context.widgetDataStore.data.first()[show]==true
            ids.forEach {manager.updateAppWidget(it,StudyWidgetViews.create(context,if(latest && explicitVisible!=false)summary else null))}
            true
        }catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){StudyWidgetViews.generic(context,unavailable=true);false}
    }
}

class StudyWidget:AppWidgetProvider(){
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){ids.forEach {manager.updateAppWidget(it,StudyWidgetViews.create(context,null))};StudyWidgetWork.enable(context);StudyWidgetWork.enqueue(context)}
    override fun onEnabled(context:Context){StudyWidgetWork.enable(context)}
    override fun onDisabled(context:Context){if(AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context,StudyWidget::class.java)).isNotEmpty())return;WorkManager.getInstance(context).apply {cancelUniqueWork(StudyWidgetWork.PERIODIC);cancelUniqueWork(StudyWidgetWork.NOW)}}
    override fun onReceive(context:Context,intent:Intent){super.onReceive(context,intent);if(intent.action==REFRESH)StudyWidgetWork.enqueue(context)}
    companion object {const val REFRESH="com.studyapp.android.widget.REFRESH"}
}
internal object StudyWidgetWork {
    const val PERIODIC="study-widget-periodic";const val NOW="study-widget-refresh"
    fun enable(context:Context){WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<StudyWidgetWorker>(30,TimeUnit.MINUTES).build())}
    fun enqueue(context:Context){if(AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context,StudyWidget::class.java)).isNotEmpty())WorkManager.getInstance(context).enqueueUniqueWork(NOW,ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<StudyWidgetWorker>().build())}
}
class StudyWidgetWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
    override suspend fun doWork():Result=if(EntryPointAccessors.fromApplication(applicationContext,StudyWidgetDependencies::class.java).widgets().refreshNow())Result.success() else Result.retry()
}
internal object StudyWidgetViews {
    fun generic(context:Context,unavailable:Boolean=false){val manager=AppWidgetManager.getInstance(context);manager.getAppWidgetIds(ComponentName(context,StudyWidget::class.java)).forEach {manager.updateAppWidget(it,create(context,null,unavailable))}}
    fun create(context:Context,summary:StudyQuickSummary?,unavailable:Boolean=false):RemoteViews {
        val views=RemoteViews(context.packageName,R.layout.study_widget)
        val headline=when {unavailable->"Open the app to refresh";summary==null->"Review queue & today's plan";summary.revisionPaused->"Revision paused · Tasks: ${summary.planned}";else->"Reviews: ${summary.available} · Tasks: ${summary.planned}"}
        val stamp=summary?.let {DateTimeFormatter.ofPattern("d MMM HH:mm").format(Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()))}
        views.setTextViewText(R.id.study_widget_status,headline+(stamp?.let {"\n$it"} ?: ""))
        views.setContentDescription(R.id.study_widget_status,headline+(stamp?.let {". Updated $it"} ?: ""))
        fun open(request:Int,extra:String)=PendingIntent.getActivity(context,request,Intent(context,MainActivity::class.java).putExtra(extra,true),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        views.setOnClickPendingIntent(R.id.study_widget_review,open(8201,"open_revision"))
        views.setOnClickPendingIntent(R.id.study_widget_today,open(8202,"open_today"))
        views.setOnClickPendingIntent(R.id.study_widget_refresh,PendingIntent.getBroadcast(context,8203,Intent(context,StudyWidget::class.java).setAction(StudyWidget.REFRESH),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return views
    }
}
