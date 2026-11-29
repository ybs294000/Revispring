package com.studyapp.android.features.settings.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.studyapp.android.core.TimerAlarms
import com.studyapp.android.core.ui.PageTitle

/** Optional capabilities, requested only after an explicit user action. */
@Composable fun PermissionsScreen() {
    val context = LocalContext.current
    fun notificationsAllowed() = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    var notifications by remember { mutableStateOf(notificationsAllowed()) }
    var precise by remember { mutableStateOf(TimerAlarms.precise(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    fun refresh() { notifications = notificationsAllowed(); precise = TimerAlarms.precise(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
        if (!notifications) message = "Notifications remain off. You can continue studying and change this later in Android settings."
    }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure { message = "Open this app's permissions in Android settings to make this change." }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("Permissions & device access", "You choose what to allow. Studying works without these optional permissions.")
        Text("Optional AI Internet access",style=MaterialTheme.typography.titleLarge)
        Text("Android grants Internet access without a system permission dialog. AI is off by default and sends only text you explicitly preview and confirm, using your own provider key. Offline readers still block remote resources. Configure or disable AI separately in Settings.")
        HorizontalDivider()
        Text("Notifications", style = MaterialTheme.typography.titleLarge)
        Text("Used for study reminders and focus/break completion alerts. Enable the alerts you want separately in Settings.")
        Text(if (notifications) "Allowed by Android" else "Not allowed by Android", color = MaterialTheme.colorScheme.primary)
        Text("Individual notification channels can still be muted in Android settings.", style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Button({ request.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth()) { Text("Allow notifications") }
        }
        OutlinedButton({ open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }, Modifier.fillMaxWidth()) { Text("Open notification settings") }
        HorizontalDivider()
        Text("Precise timer alerts", style = MaterialTheme.typography.titleLarge)
        Text("Helps focus and break timers alert on time while the app is in the background. Without access, Android may delay alerts; your saved timer and study history still work.")
        Text(if (precise) "Precise alerts are available" else "Precise alerts are not allowed", color = MaterialTheme.colorScheme.primary)
        if (Build.VERSION.SDK_INT >= 31 && !precise) {
            OutlinedButton({ open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())) }, Modifier.fillMaxWidth()) { Text("Allow precise timer alerts") }
        }
        HorizontalDivider()
        Text("Files & backups", style = MaterialTheme.typography.titleLarge)
        Text("No access to your entire storage is needed. Import and export use Android's file picker, which lets you choose each file or destination. Keep an exported backup before uninstalling or changing phones.")
        Text("Microphone",style=MaterialTheme.typography.titleLarge)
        Text("Optional, used only when you choose Record audio. Recording uses an ongoing Android notification with a Stop & save action. Imported audio playback does not need microphone access.")
        Text(if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) "Microphone allowed" else "Microphone not granted")
        OutlinedButton({open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,"package:${context.packageName}".toUri()))},Modifier.fillMaxWidth()){Text("Open app permissions")}
        Text("No camera, contacts or location access is requested. Core studying and audio playback work offline without an account or tracking.", style = MaterialTheme.typography.bodyMedium)
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
