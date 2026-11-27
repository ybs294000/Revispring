package com.studyapp.android.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.studyapp.engine.*
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Static bounded masks; no scripts, remote image loads or edits to the immutable original. */
@Singleton class OcclusionRenderer @Inject constructor(private val images: ImageStorage, @ApplicationContext private val context: Context) {
    fun bitmap(id: String): Bitmap {
        val stored = requireNotNull(images.readVerified(id)) { "Diagram is missing or damaged. Restore its bundle." }
        require(stored.asset.mimeType != "image/svg+xml") { "Use a PNG, JPEG, WebP or GIF for image occlusion. SVG can still be used in ordinary cards." }
        var sample = 1
        while(maxOf(stored.asset.width, stored.asset.height) / sample > 1600) sample *= 2
        return requireNotNull(BitmapFactory.decodeFile(stored.file.path, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })) { "Could not decode diagram" }
    }
    fun prepare(plan: ImageOcclusion, owner: String, checkActive: () -> Unit = {}): ImageOcclusion = images.withStableImages {
        plan.validate(false); checkActive()
        if(plan.renderedFor == plan.geometryKey() && plan.maskedImages.keys == plan.regions.map { it.ordinal }.toSet() && plan.maskedImages.values.all { images.readVerified(it) != null }) return@withStableImages plan
        val original = bitmap(plan.imageId)
        try {
            val masked = plan.regions.associate { region ->
                checkActive()
                val copy = original.copy(Bitmap.Config.ARGB_8888, true) ?: error("Could not prepare mask")
                try {
                    val bounds = region.pixels(copy.width, copy.height)
                    Canvas(copy).drawRect(bounds[0].toFloat(), bounds[1].toFloat(), bounds[2].toFloat(), bounds[3].toFloat(), Paint().apply { color = MASK_COLOR; style = Paint.Style.FILL; isAntiAlias = false })
                    val staged = File.createTempFile("occlusion-", ".png", context.cacheDir)
                    try {
                        staged.outputStream().use { output -> check(copy.compress(Bitmap.CompressFormat.PNG, 100, output)) { "Could not encode masked diagram" } }
                        checkActive()
                        region.ordinal to staged.inputStream().use { images.importLeased(it, "Covered region ${region.ordinal}.png", owner, checkActive).id }
                    } finally { staged.delete() }

                } finally { copy.recycle() }
            }
            plan.copy(maskedImages = masked, renderedFor = plan.geometryKey()).also { it.validate() }
        } finally { original.recycle() }
    }
    companion object { val MASK_COLOR: Int = Color.rgb(38, 50, 68) }
}
