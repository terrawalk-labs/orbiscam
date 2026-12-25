package com.n30dyn4m1c.photosphere

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.n30dyn4m1c.photosphere.metadata.GPanoMetadata
import com.n30dyn4m1c.photosphere.metadata.GPanoXmpInjector
import com.n30dyn4m1c.photosphere.orbiscam.PrivacyGpanoExporter
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SphereExportTest {
    @Test
    fun cleanExportPreservesGpsHeadingAndCrop() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val source = File.createTempFile("pano", ".jpg", dir)
        val copy = File.createTempFile("clean", ".jpg", dir)
        try {
            source.outputStream().use {
                Bitmap.createBitmap(128, 32, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
            }
            ExifInterface(source).apply {
                setLatLong(39.36, 16.22)
                setAltitude(210.0)
                setAttribute(ExifInterface.TAG_MODEL, "Test device")
                setAttribute(ExifInterface.TAG_USER_COMMENT, "Private")
                saveAttributes()
            }
            val metadata = GPanoMetadata(128, 64, 128, 32, 0, 16, poseHeadingDegrees = 27.5)
            GPanoXmpInjector.inject(source, metadata).getOrThrow()
            PrivacyGpanoExporter.exportCleanSphere(source, copy)
            assertTrue(ExifInterface(source).hasAttribute(ExifInterface.TAG_MODEL))
            val exif = ExifInterface(copy)
            assertFalse(exif.hasAttribute(ExifInterface.TAG_MODEL))
            assertFalse(exif.hasAttribute(ExifInterface.TAG_USER_COMMENT))
            assertEquals(210.0, exif.getAltitude(0.0), .01)
            assertEquals(39.36, exif.latLong!![0], .00001)
            val packet = copy.readBytes().toString(Charsets.ISO_8859_1)
            assertTrue(packet.contains("GPano:PoseHeadingDegrees=\"27.5\""))
            assertTrue(packet.contains("GPano:CroppedAreaTopPixels=\"16\""))
        } finally {
            source.delete()
            copy.delete()
        }
    }
}
