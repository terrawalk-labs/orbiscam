package com.n30dyn4m1c.photosphere

import android.graphics.Bitmap
import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.filters.SdkSuppress
import com.n30dyn4m1c.photosphere.storage.MediaExporter
import com.n30dyn4m1c.photosphere.metadata.GPanoReader
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import com.n30dyn4m1c.photosphere.metadata.GPanoMetadata
import com.n30dyn4m1c.photosphere.metadata.GPanoXmpInjector
import com.n30dyn4m1c.photosphere.orbiscam.PrivacyGpanoExporter
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SphereExportTest {
    @Test fun projectionRequiresTheCorrectNamespace() {
        val ns = GPanoXmpInjector.GPANO_NAMESPACE
        fun tagged(xml: String) = GPanoReader.isPanorama(xml.toByteArray())
        assertTrue(tagged("<a xmlns:p='$ns'><p:ProjectionType>equirectangular</p:ProjectionType></a>"))
        assertFalse(tagged("<a xmlns:p='urn:other' p:ProjectionType='equirectangular'/>"))
        assertFalse(tagged("<a xmlns:p='$ns' p:ProjectionType='cylindrical'/>"))
        assertFalse(tagged("GPano:ProjectionType=equirectangular"))
    }

    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun galleryUsesMetadataOutsideTheAlbumAndIgnoresMisleadingNames() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val temp = File.createTempFile("photo", ".jpg", context.cacheDir)
        val rows = mutableListOf<android.net.Uri>()
        fun publish(name: String) {
            val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put("_display_name", name)
                    put("mime_type", "image/jpeg")
                    put("relative_path", "Pictures/OrbisTest/")
                    put("is_pending", 1)
                }))
            rows.add(uri)
            checkNotNull(resolver.openOutputStream(uri)).use { output ->
                temp.inputStream().use { it.copyTo(output) }
            }
            resolver.update(uri, ContentValues().apply { put("is_pending", 0) }, null, null)
        }
        try {
            temp.outputStream().use {
                Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
            }
            publish("panorama_flat.jpg")
            GPanoXmpInjector.inject(temp, GPanoMetadata.forFullPano(128, 64)).getOrThrow()
            publish("renamed.jpg")
            val shown = MediaExporter.savedPanoramas(context, library = true).map { it.uri }
            assertFalse(rows.first() in shown)
            assertTrue(rows.last() in shown)
        } finally {
            rows.forEach { resolver.delete(it, null, null) }
            temp.delete()
        }
    }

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
            assertTrue(GPanoReader.isPanorama(exif.getAttributeBytes(ExifInterface.TAG_XMP)))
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
