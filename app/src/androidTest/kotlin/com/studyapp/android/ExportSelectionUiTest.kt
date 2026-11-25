package com.studyapp.android

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.android.core.ui.ExportBundleButton
import com.studyapp.engine.BundleSelection
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Test
import org.junit.Rule
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class ExportSelectionUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(ComposeUiTestConfig())
    @Test fun pickerRestorationKeepsChosenScopeAndHistoryAndCancellationDoesNotExport() {
        val request = AtomicInteger(-1)
        val result = AtomicReference<Triple<Uri, BundleSelection, Boolean>?>()
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                request.set(requestCode)
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        var selection by mutableStateOf(BundleSelection(collectionIds = setOf("first-note")))
        rule.runOnUiThread { rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews() }
        val restoration = StateRestorationTester(rule)
        restoration.setContent { MaterialTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
            ExportBundleButton(selection, export = { uri, scope, history -> result.set(Triple(uri, scope, history)) })
        } } }
        rule.onNodeWithText("Export bundle").performClick()
        rule.onNodeWithContentDescription("Include review history").performClick().assertIsOn()
        rule.onNodeWithText("Choose destination").performClick()
        rule.waitUntil(10000) { request.get() != -1 }
        rule.onNodeWithText("Export bundle").assertIsNotEnabled()
        rule.runOnIdle { selection = BundleSelection(collectionIds = setOf("second-note")) }
        restoration.emulateSavedInstanceStateRestore()
        val uri = Uri.parse("content://test-provider/export.zip")
        rule.runOnIdle { registry.dispatchResult(request.get(), Activity.RESULT_OK, Intent().setData(uri)) }
        rule.waitUntil(10000) { result.get() != null }
        assertEquals(Triple(uri, BundleSelection(collectionIds = setOf("first-note")), true), result.get())
        rule.onNodeWithText("Export bundle").assertIsEnabled()
        result.set(null)
        rule.onNodeWithText("Export bundle").performClick()
        rule.onNodeWithText("Choose destination").performClick()
        rule.runOnIdle { registry.dispatchResult(request.get(), Activity.RESULT_CANCELED, null) }
        rule.onNodeWithText("Export bundle").assertIsEnabled()
        assertNull(result.get())
    }
}
