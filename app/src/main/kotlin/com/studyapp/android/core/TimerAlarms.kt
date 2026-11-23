package com.studyapp.android.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.net.toUri
import com.studyapp.engine.validId
import com.studyapp.engine.validTime
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*

object TimerAlarms {
    fun precise(context: Context): Boolean = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    fun pending(context: Context, id: String, deadline: Long, flags: Int = PendingIntent.FLAG_UPDATE_CURRENT): PendingIntent? = PendingIntent.getBroadcast(
        context, id.hashCode(), Intent(context, TimerAlarmReceiver::class.java)
            .setData("studyapp:timer/$id/$deadline".toUri()).putExtra("session", id).putExtra("deadline", deadline), flags or PendingIntent.FLAG_IMMUTABLE)
    fun schedule(context: Context, id: String, deadline: Long) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val pending = pending(context, id, deadline) ?: return
        try {
            if (precise(context)) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, pending)
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, pending)
        } catch (_: SecurityException) {
            // Special access can be revoked between the capability check and scheduling.
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, pending)
        }
    }
    fun cancel(context: Context, id: String, deadline: Long) {
        pending(context, id, deadline, PendingIntent.FLAG_NO_CREATE)?.let { context.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("session") ?: return
        val deadline = intent.getLongExtra("deadline", -1)
        if (!validId(id) || !validTime(deadline)) return
        val pending = goAsync()
        val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:timer-delivery")
        lock.acquire(10_000)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8000) {
                    if (!TimerDelivery(context.applicationContext).deliver(id, deadline)) TimerAlarms.schedule(context.applicationContext, id, deadline)
                }
            } catch (error: Exception) { Log.e("StudyApp", "Timer alarm delivery failed; recovery work remains scheduled", error) }
            finally { if (lock.isHeld) lock.release(); pending.finish() }
        }
    }
}

class TimerRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8000) {
                    val deps = EntryPointAccessors.fromApplication(context.applicationContext, TimerDependencies::class.java)
                    deps.timers().reconcile(deps.content().sessions(), force = true)
                }
            } catch (error: Exception) { Log.e("StudyApp", "Could not restore timer alarms", error) }
            finally { pending.finish() }
        }
    }
}
