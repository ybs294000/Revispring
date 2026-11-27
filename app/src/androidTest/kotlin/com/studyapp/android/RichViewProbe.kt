package com.studyapp.android

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.studyapp.android.core.ui.RichWebView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertTrue

/** Inspect only the disposable test activity's trusted rich frames, without screenshots. */
internal class RichViewProbe(private val rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>,MainActivity>) {
    @SuppressLint("PrivateApi")
    private fun views(): List<RichWebView> {
        val result=mutableListOf<RichWebView>()
        rule.runOnUiThread {
            val roots: List<View> = if(Build.VERSION.SDK_INT>=29)WindowInspector.getGlobalWindowViews() else {
                val owner=Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
                val field=owner.javaClass.getDeclaredField("mViews").apply {isAccessible=true}
                @Suppress("UNCHECKED_CAST")
                (field.get(owner) as List<View>).toList()
            }
            fun collect(view: View){if(view is RichWebView && view.isAttachedToWindow)result+=view;if(view is ViewGroup)repeat(view.childCount){collect(view.getChildAt(it))}}
            roots.filter {it.hasWindowFocus()}.forEach(::collect)
        }
        return result
    }
    fun evaluate(view: RichWebView,script: String): String {
        val value=AtomicReference<String>();val latch=CountDownLatch(1)
        rule.runOnUiThread {view.evaluateJavascript(script){value.set(it);latch.countDown()}}
        assertTrue("Rich-frame inspection timed out",latch.await(10,TimeUnit.SECONDS));return value.get()
    }
    fun find(predicate: String): RichWebView?=views().firstOrNull {evaluate(it,"document.body && document.body.getAttribute('data-render-ready')==='true' && ($predicate)")=="true"}
}
