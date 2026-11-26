package com.studyapp.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ui.*
import com.studyapp.android.data.ImageStorage
import com.studyapp.android.features.app.AppViewModel
import com.studyapp.engine.ImageMarkup
import com.studyapp.engine.RichText
import dagger.hilt.android.EntryPointAccessors
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Inject the real Activity Result contract boundary, without driving the system file-picker UI. */
@RunWith(AndroidJUnit4::class) class ImageAttachmentUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig())
    @Test fun describedAttachmentTargetsBackAndPreservesEditsMadeWhileImportIsPending() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deps = EntryPointAccessors.fromApplication(context, TestDependencies::class.java)
        runBlocking(Dispatchers.IO) { deps.database().clearAllTables() }
        val file = File(context.cacheDir, "test-exports/picked-diagram.png").apply { parentFile!!.mkdirs() }
        val bitmap = Bitmap.createBitmap(53, 31, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.YELLOW)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri))
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val gate = CompletableDeferred<Unit>()
        val started = AtomicInteger()
        var back by mutableStateOf("Original draft")
        var front by mutableStateOf("Front stays here")
        val inserted = AtomicBoolean(false)
        var storedId: String? = null
        lateinit var vm: AppViewModel
        compose.runOnUiThread {
            vm = ViewModelProvider(compose.activity)[AppViewModel::class.java]
            compose.activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews()
        }
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
                val currentBack = back
                MaterialTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    Column {
                        Text(front); Text(back)
                        AttachImageButton(listOf(ImageField("front", "Front"), ImageField("back", "Back")), { selected ->
                            started.incrementAndGet(); gate.await(); vm.importImage(selected, "attachment-test-owner")
                        }) { field, asset, description ->
                            if (field == "back") back = ImageMarkup.append(currentBack, asset.id, description, 40_000)
                            else front = ImageMarkup.append(front, asset.id, description, 20_000)
                            storedId = asset.id; inserted.set(true)
                        }
                    }
                } }
        }
        try {
            compose.onNodeWithText("Attach image").performClick()
            compose.onNodeWithText("Field: Front").performClick()
            compose.onNodeWithText("Back", substring = false).performClick()
            compose.onNodeWithText("Image description").performTextInput("Cell [diagram]")
            compose.onNodeWithText("Choose image").performClick()
            compose.waitUntil(10000) { started.get() >= 1 }
            restoration.emulateSavedInstanceStateRestore()
            compose.waitUntil(10000) { started.get() >= 2 }
            compose.onNodeWithText("Field: Back").assertExists()
            compose.onNodeWithText("Cell [diagram]").assertExists()
            compose.runOnIdle { back = "Edited while importing" }
            compose.waitForIdle()
            gate.complete(Unit)
            compose.waitUntil(20000) { inserted.get() }
            compose.runOnIdle {
                assertEquals("Front stays here", front)
                assertTrue(back.startsWith("Edited while importing\n\n"))
                assertEquals("Cell [diagram]", RichText.render(back).images[storedId])
            }
            assertNotNull(ImageStorage(context).readVerified(storedId!!))
        } finally {
            gate.complete(Unit)
            storedId?.let { ImageStorage(context).readVerified(it)?.file?.parentFile?.deleteRecursively() }
            file.delete()
        }
    }
}
