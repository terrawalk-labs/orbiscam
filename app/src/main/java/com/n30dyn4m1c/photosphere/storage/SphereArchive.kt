package com.n30dyn4m1c.photosphere.storage

import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Stream only the selected winners. JPEGs retain their original EXIF, including pose. */
object SphereArchive {
    fun write(output: OutputStream, frames: List<File>) {
        require(frames.isNotEmpty())
        val manifest = JSONArray()
        ZipOutputStream(output.buffered(65536)).use { zip ->
            zip.setLevel(Deflater.NO_COMPRESSION)
            frames.forEach { file ->
                require(file.length() > 0 && file.parentFile == frames.first().parentFile)
                val comment = ExifInterface(file).getAttribute(ExifInterface.TAG_USER_COMMENT)
                val item = JSONObject().put("file", file.name)
                comment?.split(';')?.forEach { field ->
                    val key = field.substringBefore('=')
                    val value = field.substringAfter('=')
                    when (key) {
                        "matrix" -> item.put(key, JSONArray(value.split(',').map { it.toDouble() }))
                        "index", "yaw", "pitch", "roll", "hfov", "vfov" ->
                            value.toDoubleOrNull()?.let { item.put(key, it) }
                    }
                }
                manifest.put(item)
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip, 65536) }
                zip.closeEntry()
            }
            val config = File(frames.first().parentFile, SphereImageStore.CAPTURE_SUMMARY_FILE)
            if (config.isFile) {
                zip.putNextEntry(ZipEntry(config.name))
                config.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(JSONObject().put("version", 1).put("frames", manifest).toString(2).toByteArray())
            zip.closeEntry()
        }
    }
}
