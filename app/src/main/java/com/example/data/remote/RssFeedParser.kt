package com.example.data.remote

import android.util.Xml
import com.example.model.RawNewsItem
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object RssFeedParser {

    private val dateFormats = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss z",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss z",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd HH:mm:ss"
    )

    fun parse(
        xmlContent: String,
        sourceId: String,
        sourceName: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<RawNewsItem> {
        val items = mutableListOf<RawNewsItem>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xmlContent))

        var insideEntry = false
        var currentTitle = ""
        var currentLink = ""
        var currentDescription = ""
        var currentPubDate = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase(Locale.US)
                    if (tag == "item" || tag == "entry") {
                        insideEntry = true
                        currentTitle = ""
                        currentLink = ""
                        currentDescription = ""
                        currentPubDate = ""
                    } else if (insideEntry) {
                        when (tag) {
                            "title" -> currentTitle = safeNextText(parser)
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                val text = safeNextText(parser)
                                currentLink = if (!href.isNullOrBlank()) href else text
                            }
                            "description", "summary", "content", "content:encoded" -> {
                                val text = safeNextText(parser)
                                if (currentDescription.isBlank() && text.isNotBlank()) {
                                    currentDescription = text
                                }
                            }
                            "pubdate", "published", "updated", "dc:date" -> {
                                val text = safeNextText(parser)
                                if (currentPubDate.isBlank() && text.isNotBlank()) {
                                    currentPubDate = text
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase(Locale.US)
                    if ((tag == "item" || tag == "entry") && insideEntry) {
                        insideEntry = false
                        val cleanTitle = cleanHtml(currentTitle)
                        val cleanSnippet = cleanHtml(currentDescription).take(450)
                        val cleanLink = currentLink.trim()
                        if (cleanTitle.isNotBlank()) {
                            val publishedMs = parseDateToEpoch(currentPubDate) ?: nowEpochMs
                            val id = stableId("$sourceId|${cleanLink.ifBlank { cleanTitle }}")
                            items.add(
                                RawNewsItem(
                                    id = id,
                                    title = cleanTitle,
                                    snippet = cleanSnippet,
                                    sourceId = sourceId,
                                    sourceName = sourceName,
                                    url = cleanLink,
                                    publishedAtEpochMs = publishedMs
                                )
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return items
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            if (parser.next() == XmlPullParser.TEXT) {
                val result = parser.text ?: ""
                parser.nextTag()
                result
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun cleanHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun parseDateToEpoch(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim()
            .replace("GMT", "+0000")
            .replace("UTC", "+0000")
            .replace("EDT", "-0400")
            .replace("EST", "-0500")
            .replace("CET", "+0100")
            .replace("CEST", "+0200")

        for (pattern in dateFormats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(normalized)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return null
    }

    fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
