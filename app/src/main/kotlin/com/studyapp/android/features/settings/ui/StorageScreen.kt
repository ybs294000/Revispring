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

@Composable fun StorageScreen(vm: AppViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("Storage", "Reclaim files left behind by edits and deleted content.")
        Text("Cleanup keeps saved content, images used by historical attempts/reviews and images attached to unfinished editors. It removes obsolete database payload versions, unused Anki source archives and released image objects that are no longer referenced.")
        Text("Images from older builds or abandoned drafts are conservatively protected. Cleanup does not remove your external backups or other files. It does not erase study history.")
        Button(vm::cleanStorage, enabled = !busy) { Text("Clean unused files") }
    }
}
