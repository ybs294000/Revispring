package com.studyapp.android.data

import android.content.Context
import com.studyapp.engine.StudyBundle
import com.studyapp.engine.StudyPack
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*

/** Blocking I/O adapter. The ViewModel dispatches import/export work off the main thread. */
@Singleton class BundleFiles @Inject constructor(@ApplicationContext private val context: Context, private val images: ImageStorage) {
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun preview(input: InputStream, checkActive: () -> Unit = {}): StudyBundle.Candidate {
        val candidate = StudyBundle.read(input, context.cacheDir, checkActive)
        try {
            candidate.media.forEach { asset ->
                checkActive()
                require(images.inspect(candidate.image(asset.id), asset.name, checkActive) == asset) { "Image metadata does not match its bytes" }
            }
            return candidate
        } catch (error: Throwable) { candidate.close(); throw error }
    }

    fun export(pack: StudyPack, checkActive: () -> Unit = {}): File {
        val media = StudyBundle.mediaIds(pack).map { id ->
            checkActive(); requireNotNull(images.readVerified(id)) { "An image is missing or damaged; export was not written" }.asset
        }
        val file = File.createTempFile("study-export-", ".zip", context.cacheDir)
        try {
            file.outputStream().use { output ->
                StudyBundle.write(pack, media, { id -> requireNotNull(images.readVerified(id)) { "Image is missing or damaged" }.open() }, output, checkActive)
                output.fd.sync()
            }
            return file
        } catch (error: Throwable) { file.delete(); throw error }
    }

    /** Publish immutable media before the DB transaction; failed imports can leave unreferenced
     * objects, but never records pointing at absent media. Reclamation must account for history.
     */
    fun publishImages(candidate: StudyBundle.Candidate, checkActive: () -> Unit = {}) {
        candidate.media.forEach { asset ->
            checkActive()
            val actual = candidate.image(asset.id).inputStream().use { images.import(it, asset.name, checkActive) }
            require(actual == asset) { "Image changed after preview" }
        }
    }

    fun discard(candidate: StudyBundle.Candidate) { cleanup.launch { candidate.close() } }
}
