package com.n30dyn4m1c.photosphere.orbiscam

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/** Encoded samples in extractor order. PTS may be non-monotonic for B frames. */
internal fun writeVideoTimeline(dir: File) {
    val extractor = MediaExtractor()
    val tmp = File(dir, "video_pts.csv.tmp")
    try {
        extractor.setDataSource(File(dir, "video.mp4").absolutePath)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }
        extractor.selectTrack(track)
        tmp.bufferedWriter().use { out ->
            out.write("timestamp_us,sample_index,key_frame\n")
            var index = 0
            while (extractor.sampleTrackIndex >= 0) {
                val sync = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC
                out.write("${extractor.sampleTime},${index++},$sync\n")
                if (!extractor.advance()) break
            }
        }
        check(tmp.renameTo(File(dir, "video_pts.csv")))
    } finally {
        extractor.release()
        tmp.delete()
    }
}
