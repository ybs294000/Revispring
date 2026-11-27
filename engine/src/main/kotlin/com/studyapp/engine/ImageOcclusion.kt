package com.studyapp.engine

import java.security.MessageDigest
import kotlinx.serialization.Serializable

@Serializable data class OcclusionRegion(
    val ordinal: Int, val left: Int, val top: Int, val right: Int, val bottom: Int,
    val answer: String,
) {
    fun validateGeometry() {
        require(ordinal in 1..1000 && left in 0..9999 && top in 0..9999 && right in (left+1)..10000 && bottom in (top+1)..10000) { "Choose a nonempty region within the image" }
    }
    fun validate() {
        validateGeometry()
        require(answer.isNotBlank() && answer.length <= 3000) { "Add an answer description for each covered region" }
    }
    /** Floor leading edges and ceil trailing edges so even a tiny region covers at least one pixel. */
    fun pixels(width: Int, height: Int): List<Int> {
        validate(); require(width in 1..12000 && height in 1..12000)
        return listOf(left * width / 10000, top * height / 10000, (right * width + 9999) / 10000, (bottom * height + 9999) / 10000)
    }
}

@Serializable data class ImageOcclusion(
    val imageId: String,
    val regions: List<OcclusionRegion>,
    val maskedImages: Map<Int, String> = emptyMap(),
    val renderedFor: String = "",
    // An explicit Markdown reference keeps the original reachable in portable bundles and media cleanup.
    val description: String = "Original diagram",
    val originalImage: String = ImageMarkup.append("", imageId, description, 2000),
) {
    fun validate(generated: Boolean = true) {
        require(validMediaId(imageId) && originalImage == ImageMarkup.append("", imageId, description, 2000))
        require(regions.size in 1..20 && regions.map { it.ordinal }.distinct().size == regions.size) { "Use 1–20 regions with stable distinct ordinals" }
        regions.forEach { it.validate() }
        require(maskedImages.values.all(::validMediaId))
        if(generated) require(maskedImages.keys == regions.map { it.ordinal }.toSet() && renderedFor == geometryKey()) { "Regenerate masks after changing the image or regions" }
    }
    fun geometryKey(): String {
        val geometry = imageId + ":" + regions.sortedBy { it.ordinal }.joinToString(";") { "${it.ordinal},${it.left},${it.top},${it.right},${it.bottom}" }
        return MessageDigest.getInstance("SHA-256").digest(geometry.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
