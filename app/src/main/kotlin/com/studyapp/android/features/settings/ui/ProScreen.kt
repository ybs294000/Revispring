package com.studyapp.android.features.settings.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studyapp.android.BuildConfig
import com.studyapp.android.core.ui.PageTitle
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.ProAccess

private fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.takeIf { it !== this }?.activity(); else -> null }
@Composable fun ProScreen(vm: AppViewModel) {
    val state by vm.billing.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current.activity()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("Study tools", "Your saved content and core learning tools stay accessible.")
        Text("Quizzes, flashcards, notes, recall schedules, individual editing, manual backup and restore remain free.")
        Text("Conveniences: named exam presets, bulk collection management and automatic backups to a folder you choose.")
        when {
            BuildConfig.PRIVATE_BETA -> Text("This private beta includes every convenience. Purchases are disabled; you cannot be charged.")
            !BuildConfig.BILLING_ENABLED -> Text("All conveniences are currently included. Purchases are unavailable in this build.")
            state.access == ProAccess.OWNED -> Text("Pro is available. Verified ownership is kept offline on this device; Restore purchases checks your Google Play account again.")
            state.access == ProAccess.PENDING -> Text("Payment is pending. Pro unlocks when Google Play confirms payment. Keep studying with the free tools meanwhile.")
            else -> Button({ activity?.let(vm.billing::purchase) }, enabled = !state.busy && state.price != null && activity != null) { Text(state.price?.let { "One-time upgrade · $it" } ?: "Checking Google Play price…") }
        }
        if (BuildConfig.BILLING_ENABLED) {
            OutlinedButton({ vm.billing.refreshAsync() }, enabled = !state.busy) { Text("Restore purchases") }
            Text("Use the same Google Play account on another device. Study backups do not transfer purchase ownership.", style = MaterialTheme.typography.bodySmall)
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.message?.let { Text(it) }
    }
}

@Composable fun ConvenienceGate(vm: AppViewModel, content: @Composable () -> Unit) {
    val state by vm.billing.state.collectAsStateWithLifecycle()
    if (state.unlocked) content() else ProScreen(vm)
}
