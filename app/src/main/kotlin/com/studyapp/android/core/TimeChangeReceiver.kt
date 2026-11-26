package com.studyapp.android.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_BOOT_COMPLETED)) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8000) {
                    val dependencies = EntryPointAccessors.fromApplication(context.applicationContext, ReminderDependencies::class.java)
                    dependencies.reminders().reconcile(dependencies.settings().preferences.first(), dependencies.features())
                }
            } catch (error: Exception) { Log.e("StudyApp", "Could not reschedule reminder after a clock change", error) }
            finally { pending.finish() }
        }
    }
}
