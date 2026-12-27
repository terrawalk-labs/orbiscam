package com.n30dyn4m1c.photosphere.metadata

import android.util.Xml
import org.xmlpull.v1.XmlPullParser

/** Accept RDF properties written as either elements or attributes, regardless of prefix. */
object GPanoReader {
    fun isPanorama(packet: ByteArray?): Boolean {
        if (packet == null || packet.isEmpty() || packet.size > 1024 * 1024) return false
        return runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(packet.inputStream(), null)
            var found = false
            while (parser.nextToken() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.DOCDECL) return false
                if (parser.eventType != XmlPullParser.START_TAG) continue
                val ns = GPanoXmpInjector.GPANO_NAMESPACE
                val projection = if (parser.namespace == ns && parser.name == "ProjectionType") {
                    parser.nextText()
                } else parser.getAttributeValue(ns, "ProjectionType")
                if (projection?.trim().equals("equirectangular", ignoreCase = true)) found = true
            }
            found
        }.getOrDefault(false)
    }
}
