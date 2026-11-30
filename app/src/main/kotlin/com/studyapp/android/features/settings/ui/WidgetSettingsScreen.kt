@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.studyapp.android.features.settings.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.*
import com.studyapp.android.core.ui.*
import com.studyapp.android.features.app.AppViewModel
import dagger.hilt.android.EntryPointAccessors

@Composable fun WidgetSettingsScreen(vm:AppViewModel){
    val context=LocalContext.current
    val widgets=remember(context){EntryPointAccessors.fromApplication(context.applicationContext,StudyWidgetDependencies::class.java).widgets()}
    val options by widgets.options.collectAsStateWithLifecycle()
    val error by widgets.error.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        PageTitle("Widgets & quick study","Open your review queue and today's plan from the launcher.")
        Text("The study widget shows generic actions by default. You may opt into review/task counts on your home screen. It never displays note text, answers, subject names or AI credentials.")
        if(!options.loaded)LinearProgressIndicator(Modifier.fillMaxWidth())
        else if(options.error)Text("Widget options could not be read. Details are withheld; your saved study data is unchanged.",color=MaterialTheme.colorScheme.error)
        else SwitchRow("Show counts on study widget",options.showCounts,"Counts are visible to anyone who can see the home screen. Turning them off keeps the Review and Today actions.",widgets::counts)
        error?.let {Text(it,color=MaterialTheme.colorScheme.error)}
        val manager=AppWidgetManager.getInstance(context)
        if(manager.isRequestPinAppWidgetSupported)OutlinedButton({
            val requested=runCatching {manager.requestPinAppWidget(ComponentName(context,StudyWidget::class.java),null,null)}.getOrDefault(false)
            vm.message.value=if(requested)"Use Android's launcher confirmation to add the widget." else "This launcher could not start widget placement. Use its widget picker."
        }){Text("Add study widget")}
        else Text("Add the Study widget from your launcher's widget picker.")
        OutlinedButton({widgets.refresh();vm.message.value="Widget refresh requested."}){Text("Refresh study widget")}
        Text("Refresh runs after study actions, when opening the app and approximately every 30 minutes. Android may delay background updates. The widget shows when its counts were calculated; tap Refresh for a new snapshot. Resize it if you use very large text.")
        HorizontalDivider()
        Text("Launcher shortcuts",style=MaterialTheme.typography.titleLarge)
        Text("Long-press the app icon for Review and Today. Shortcuts open the saved queue or plan; they do not start or submit a study session.")
        if(StudyShortcuts.pinSupported(context))FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf("review" to "Review","today" to "Today").forEach {(id,title)->OutlinedButton({
                val requested=runCatching {StudyShortcuts.pin(context,id)}.getOrDefault(false)
                vm.message.value=if(requested)"Confirm shortcut placement in your launcher." else "The launcher could not start shortcut placement."
            }){Text("Pin $title shortcut")}}
        }
        HorizontalDivider()
        Text("Keyboard & large screens",style=MaterialTheme.typography.titleLarge)
        Text("On the main screens, Ctrl+Alt+1–5 switches between Library, Review, Today, History and Settings. Tab moves through controls; Enter or Space activates the focused control. Editors keep ordinary text-editing shortcuts. Wide main screens use a side navigation rail; note reading width is adjustable in Reading settings.")
    }
}
