package com.studyapp.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.studyapp.engine.SafeZip
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Exercises java.nio staging and platform ZIP/Unicode behaviour on the minimum Android SDK. */
@RunWith(AndroidJUnit4::class) class SafeZipAndroidTest {
    @Test fun stagedArchivePreservesUnicodeAndRejectsTraversalOnAndroid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parent = File(context.cacheDir, "archive-test-${UUID.randomUUID()}").apply { mkdirs() }
        fun archive(path: String): ByteArray = ByteArrayOutputStream().use { bytes ->
            ZipOutputStream(bytes).use { zip -> zip.putNextEntry(ZipEntry(path)); zip.write("# Biology".toByteArray()); zip.closeEntry() }
            bytes.toByteArray()
        }
        try {
            SafeZip.stage(archive("Notes/细胞.md").inputStream(), parent).use { staged ->
                assertEquals("# Biology", staged.files.getValue("Notes/细胞.md").readText())
            }
            try { SafeZip.stage(archive("../outside.md").inputStream(), parent).close(); fail("Traversal accepted") }
            catch (_: IllegalArgumentException) {}
            // Newer Android rejects traversal while opening ZipFile, before our own path check.
            catch (_: java.util.zip.ZipException) {}
            assertTrue(parent.list()!!.isEmpty())
        } finally { parent.deleteRecursively() }
    }
}
