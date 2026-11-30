package com.studyapp.android.features.settings.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.core.ui.PageTitle
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.data.StorageUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private fun storageBytes(bytes:Long):String=when {
    bytes>=1024*1024->String.format(Locale.ROOT,"%.1f MiB",bytes/(1024.0*1024))
    bytes>=1024->String.format(Locale.ROOT,"%.1f KiB",bytes/1024.0)
    else->"$bytes bytes"
}
@Composable fun StorageScreen(vm:AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var sizes by remember {mutableStateOf<StorageUsage?>(null)}
    var retry by remember {mutableIntStateOf(0)}
    var error by remember {mutableStateOf(false)}
    LaunchedEffect(retry,busy){if(!busy){error=false;try{sizes=withContext(Dispatchers.IO){vm.storageUsage.measure()}}catch(cancelled:kotlinx.coroutines.CancellationException){throw cancelled}catch(_:Exception){error=true}}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("Storage", "Private study data on this device.")
        sizes?.let {usage->
            Text("Measured app data · ${storageBytes(usage.bytes)}",style=MaterialTheme.typography.titleLarge)
            Text("Includes the database, private media, unfinished work and app cache. Excludes the installed APK, external backups and files in other apps. Sizes can change while study continues.")
            usage.categories.forEach {category->
                Text("${category.title}: ${storageBytes(category.bytes)} · ${category.files} files${if(category.complete)"" else " · partial measurement"}")
            }
            if(!usage.complete)Text("Some paths could not be measured or exceeded the inspection budget. No files were changed.")
        } ?: run {if(!error)LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(error)Text("Could not measure all app data. Your saved content has not been changed.",color=MaterialTheme.colorScheme.error)
        OutlinedButton({retry++},enabled=!busy){Text("Refresh storage sizes")}
        HorizontalDivider()
        Text("Reclaim unused files",style=MaterialTheme.typography.titleLarge)
        Text("Cleanup keeps saved content, images used by historical attempts/reviews and images attached to unfinished editors. It removes obsolete database payload versions, unused Anki source archives and released image objects that are no longer referenced.")
        Text("Images from older builds or abandoned drafts are conservatively protected. Cleanup does not remove original audio/PDF attachments, external backups or other files. It does not erase study history.")
        Button(vm::cleanStorage, enabled = !busy) { Text("Clean unused files") }
    }
}
