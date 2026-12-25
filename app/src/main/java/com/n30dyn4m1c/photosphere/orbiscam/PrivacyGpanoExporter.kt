package com.n30dyn4m1c.photosphere.orbiscam

import androidx.exifinterface.media.ExifInterface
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

    fun exportCleanSphere(sourceJpeg: File, destJpeg: File) {
        require(sourceJpeg.canonicalFile != destJpeg.canonicalFile)
        sourceJpeg.copyTo(destJpeg, overwrite = true)
        val exif = ExifInterface(destJpeg)
        val xmp = exif.getAttributeBytes(ExifInterface.TAG_XMP)
        for (tag in STRIP_TAGS) exif.setAttribute(tag, null)
        exif.saveAttributes()
        // Never replace a partial panorama's crop and compass data with a generic full sphere.
        val clean = ExifInterface(destJpeg)
        check(xmp.contentEquals(clean.getAttributeBytes(ExifInterface.TAG_XMP))) { "GPano metadata changed" }
        check(STRIP_TAGS.none { clean.hasAttribute(it) }) { "EXIF cleanup failed" }
    }
}
