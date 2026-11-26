package com.studyapp.android.features.audio

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.studyapp.android.MainActivity
import com.studyapp.android.R
import com.studyapp.engine.Portability
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import javax.inject.Inject

@AndroidEntryPoint class AudioRecordingService: Service() {
    @Inject lateinit var control: AudioRecorder
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var recorder: MediaRecorder?=null
    private var draft: AudioCaptureDraft?=null
    private var focus: AudioFocusRequest?=null
    private var ticker: Job?=null
    private var stopping=false
    override fun onBind(intent: Intent?)=null
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        if(intent?.action==STOP) {stopAndSave();return START_NOT_STICKY}
        if(recorder!=null || stopping)return START_NOT_STICKY
        try {
            require(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)
            val value=Portability.json.decodeFromString<AudioCaptureDraft>(requireNotNull(intent?.getStringExtra("draft")));value.validate();draft=value
            foreground()
            val manager=getSystemService(AudioManager::class.java)
            focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener {change->if(change==AudioManager.AUDIOFOCUS_LOSS || change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)stopAndSave()}.build()
            require(manager.requestAudioFocus(focus!!)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {"Another app is using audio"}
            val output=control.stage(value)
            @Suppress("DEPRECATION") val next=if(Build.VERSION.SDK_INT>=31)MediaRecorder(this) else MediaRecorder()
            recorder=next
            next.setAudioSource(MediaRecorder.AudioSource.MIC);next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setAudioSamplingRate(44100);next.setAudioEncodingBitRate(96000);next.setOutputFile(output.path);next.setMaxFileSize(128*1024*1024L);next.setMaxDuration(24*60*60*1000)
            next.setOnInfoListener {_,what,_->if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED || what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)stopAndSave()}
            next.setOnErrorListener {_,_,_->stopAndSave()};next.prepare();next.start()
            val started=SystemClock.elapsedRealtime();control.recording(0)
            ticker=scope.launch {while(isActive){delay(1000);control.recording(SystemClock.elapsedRealtime()-started)}}
        } catch(_: Exception) {
            release();control.failed("Recording could not start. Check microphone access and available storage. Any draft has been kept for recovery.");stopSelf()
        }
        return START_NOT_STICKY
    }
    private fun foreground() {
        val manager=getSystemService(NotificationManager::class.java);manager.createNotificationChannel(NotificationChannel(CHANNEL,"Audio recording",NotificationManager.IMPORTANCE_LOW))
        val activity=PendingIntent.getActivity(this,42,Intent(this,MainActivity::class.java).putExtra("open_audio",true),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,43,Intent(this,AudioRecordingService::class.java).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_today).setContentTitle("Recording audio note").setContentText("Tap Stop & save when you finish.").setOngoing(true).setContentIntent(activity).addAction(0,"Stop & save",stop).build()
        ServiceCompat.startForeground(this,4301,notification,if(Build.VERSION.SDK_INT>=30)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
    }
    private fun stopAndSave() {
        if(stopping)return
        val value=draft ?: run {stopSelf();return};stopping=true;ticker?.cancel()
        runCatching {recorder?.stop()};release();control.saving()
        scope.launch {
            try {control.saved(control.commit(value.id))}
            catch(cancelled: CancellationException){throw cancelled}
            catch(_: Exception){control.failed("The recording could not be saved. Its draft is kept; open Recover recordings to try again. Very short recordings may contain no audio.")}
            finally {control.refreshDrafts();ServiceCompat.stopForeground(this@AudioRecordingService,ServiceCompat.STOP_FOREGROUND_REMOVE);stopSelf()}
        }
    }
    private fun release() {ticker?.cancel();runCatching {recorder?.release()};recorder=null;focus?.let {getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it)};focus=null}
    override fun onTaskRemoved(rootIntent: Intent?) {stopAndSave()}
    override fun onDestroy() {
        if(recorder!=null) {runCatching {recorder?.stop()};control.failed("Recording was interrupted. Check Recover recordings for a completed draft.")}
        release();scope.cancel();super.onDestroy()
    }
    companion object {const val STOP="com.studyapp.audio.STOP_RECORDING";private const val CHANNEL="audio-recording"}
}
