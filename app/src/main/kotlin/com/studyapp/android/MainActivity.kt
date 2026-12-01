package com.studyapp.android
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.app.ui.StudyApp
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
@AndroidEntryPoint class MainActivity : ComponentActivity() {
    internal var onStudyKey:((android.view.KeyEvent)->Boolean)?=null
    // Public Activity/Window.Callback override. AndroidX core marks its inherited bridge class
    // library-only; forwarding to super retains the documented platform compatibility dispatch.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean=if(onStudyKey?.invoke(event)==true)true else super.dispatchKeyEvent(event)
    override fun onDestroy(){onStudyKey=null;super.onDestroy()}
    private val vm: AppViewModel by viewModels()
    override fun onResume() { super.onResume(); vm.billing.refreshAsync();com.studyapp.android.core.StudyWidgetWork.enqueue(applicationContext) }
    override fun onProvideKeyboardShortcuts(data:MutableList<android.view.KeyboardShortcutGroup>?,menu:android.view.Menu?,deviceId:Int){
        super.onProvideKeyboardShortcuts(data,menu,deviceId)
        data?.add(android.view.KeyboardShortcutGroup("Main screens",listOf("Library","Review","Today","History","Settings").mapIndexed {i,title->android.view.KeyboardShortcutInfo(title,android.view.KeyEvent.KEYCODE_1+i,android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_ALT_ON)}))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)
        lifecycleScope.launch(Dispatchers.IO){com.studyapp.android.core.StudyShortcuts.update(applicationContext)}
        val session = intent.getStringExtra("open_session")?.takeIf { com.studyapp.engine.validId(it) }
        val initial = if (intent.getBooleanExtra("open_audio",false)) "audio" else if (session != null) "session/$session" else if (intent.getBooleanExtra("open_today", false)) "today" else if (intent.getBooleanExtra("open_revision", false)) "revision" else "library"
        setContent { StudyApp(vm, initial) }
    }
}
