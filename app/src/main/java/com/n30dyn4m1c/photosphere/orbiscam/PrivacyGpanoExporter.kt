package com.n30dyn4m1c.photosphere.orbiscam

import androidx.exifinterface.media.ExifInterface
import com.n30dyn4m1c.photosphere.metadata.GPanoMetadata
import com.n30dyn4m1c.photosphere.metadata.GPanoXmpInjector
import java.io.File

/**
 * Exports a Google Maps–ready equirectangular 360° JPEG copy with GPano XMP
 * tags preserved while stripping personal/device-identifying EXIF metadata.
 *
 * Original capture files are never modified.
 */
object PrivacyGpanoExporter {

    private val STRIP_TAGS = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_CAMERA_OWNER_NAME,
        ExifInterface.TAG_BODY_SERIAL_NUMBER,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_LENS_SERIAL_NUMBER,
        ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_USER_COMMENT,
    )

    fun exportCleanSphere(
        sourceJpeg: File,
        destJpeg: File,
        widthPx: Int,
        heightPx: Int,
        latitude: Double? = null,
        longitude: Double? = null,
    ): File {
        require(sourceJpeg.isFile) { "Source JPEG not found: ${sourceJpeg.absolutePath}" }
        destJpeg.parentFile?.mkdirs()
        sourceJpeg.copyTo(destJpeg, overwrite = true)

        // Strip device/personal EXIF tags and keep only optional GPS coordinates.
        val exif = ExifInterface(destJpeg.absolutePath)
        for (tag in STRIP_TAGS) {
            exif.setAttribute(tag, null)
        }
        if (latitude != null && longitude != null) {
            exif.setLatLong(latitude, longitude)
        }
        exif.saveAttributes()

        // Re-inject lossless GPano XMP header for Google Maps / 360 viewers.
        GPanoXmpInjector.inject(
            destJpeg,
            GPanoMetadata.forFullPano(widthPx, heightPx),
        ).getOrThrow()
        return destJpeg
    }
}
