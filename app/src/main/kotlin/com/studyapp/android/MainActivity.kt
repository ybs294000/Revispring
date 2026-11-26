package com.studyapp.android
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.android.features.app.ui.StudyApp
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
@AndroidEntryPoint class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    override fun onResume() { super.onResume(); vm.billing.refreshAsync() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val session = intent.getStringExtra("open_session")?.takeIf { com.studyapp.engine.validId(it) }
        val initial = if (intent.getBooleanExtra("open_audio",false)) "audio" else if (session != null) "session/$session" else if (intent.getBooleanExtra("open_today", false)) "today" else if (intent.getBooleanExtra("open_revision", false)) "revision" else "library"
        setContent { StudyApp(vm, initial) }
    }
}
