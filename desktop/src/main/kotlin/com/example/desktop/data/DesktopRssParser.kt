package com.example.desktop.data

import com.example.model.RawNewsItem
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

object DesktopRssParser {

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
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }

        val sanitizedXml = xmlContent.removePrefix("\uFEFF").trimStart()
        if (sanitizedXml.isBlank()) return emptyList()
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(sanitizedXml)))
        val root = doc.documentElement ?: return emptyList()

        val entryNodes = mutableListOf<Element>()
        collectElements(root, setOf("item", "entry"), entryNodes)

        for (elem in entryNodes) {
            val title = firstChildText(elem, listOf("title"))
            val cleanTitle = cleanHtml(title)
            if (cleanTitle.isBlank()) continue

            val link = firstLink(elem).trim()
            val descRaw = firstChildText(elem, listOf("description", "summary", "content:encoded", "content"))
            val cleanSnippet = cleanHtml(descRaw).take(450)
            val dateRaw = firstChildText(elem, listOf("pubDate", "published", "updated", "dc:date"))
            val publishedMs = parseDateToEpoch(dateRaw) ?: nowEpochMs

            items.add(
                RawNewsItem(
                    id = stableId("$sourceId|${link.ifBlank { cleanTitle }}"),
                    title = cleanTitle,
                    snippet = cleanSnippet,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    url = link,
                    publishedAtEpochMs = publishedMs
                )
            )
        }
        return items
    }

    private fun collectElements(node: Node, names: Set<String>, out: MutableList<Element>) {
        if (node.nodeType == Node.ELEMENT_NODE) {
            val el = node as Element
            if (el.tagName.lowercase(Locale.US) in names) {
                out.add(el)
                return
            }
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectElements(children.item(i), names, out)
        }
    }

    private fun firstChildText(parent: Element, candidateTags: List<String>): String {
        val children = parent.childNodes
        for (tag in candidateTags) {
            val lowerTarget = tag.lowercase(Locale.US)
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n.nodeType == Node.ELEMENT_NODE && n.nodeName.lowercase(Locale.US) == lowerTarget) {
                    val txt = n.textContent.orEmpty().trim()
                    if (txt.isNotBlank()) return txt
                }
            }
        }
        return ""
    }

    private fun firstLink(parent: Element): String {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n.nodeName.lowercase(Locale.US) == "link") {
                val el = n as Element
                val href = el.getAttribute("href").orEmpty().trim()
                if (href.isNotBlank()) return href
                val txt = el.textContent.orEmpty().trim()
                if (txt.isNotBlank()) return txt
            }
        }
        return ""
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
                // Next format
            }
        }
        return null
    }

    fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
