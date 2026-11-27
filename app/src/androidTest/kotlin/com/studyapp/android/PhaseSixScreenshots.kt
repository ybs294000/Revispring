package com.studyapp.android

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** Only explicit development captures; shell-owned output survives disposable test uninstall. */
internal object PhaseSixScreenshots {
    fun capture(name: String) {
        if(Build.VERSION.SDK_INT<37 || InstrumentationRegistry.getArguments().getString("capturePhaseSixScreenshots")!="true")return
        require(Regex("phase6-[a-z-]+\\.png").matches(name))
        val context=ApplicationProvider.getApplicationContext<Context>();val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(150,3000)
        val image=automation.takeScreenshot() ?: error("Screenshot unavailable");val file=File(context.cacheDir,name)
        try {
            file.outputStream().use {check(image.compress(Bitmap.CompressFormat.PNG,100,it))}
            val descriptors=automation.executeShellCommandRw("sh")
            ParcelFileDescriptor.AutoCloseOutputStream(descriptors[1]).use {output->
                output.write("run-as ${context.packageName} cat cache/$name > /data/local/tmp/$name\nwc -c < /data/local/tmp/$name\n".toByteArray(Charsets.UTF_8))
            }
            val size=ParcelFileDescriptor.AutoCloseInputStream(descriptors[0]).use {it.readBytes().toString(Charsets.UTF_8).trim().toLong()}
            check(size==file.length()) {"Screenshot transport was incomplete"}
        } finally {image.recycle();file.delete()}
    }
}
