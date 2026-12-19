package com.elderadio.app.sync

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedPodcastEpisode(
    val guid: String,
    val title: String,
    val audioUrl: String,
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val pubDate: String = ""
)

data class ParsedPodcastFeed(
    val title: String,
    val author: String = "",
    val imageUrl: String = "",
    val episodes: List<ParsedPodcastEpisode> = emptyList()
)

object RssPodcastParser {

    fun parse(xmlContent: String): ParsedPodcastFeed {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(ByteArrayInputStream(xmlContent.toByteArray(StandardCharsets.UTF_8)))
        val channel = doc.getElementsByTagName("channel").item(0) as? Element
            ?: return ParsedPodcastFeed(title = "Podcast")

        val title = firstDirectChildText(channel, "title").ifBlank { "Podcast" }
        val author = firstDirectChildText(channel, "itunes:author")
            .ifBlank { firstDirectChildText(channel, "author") }
            .ifBlank { firstDirectChildText(channel, "managingEditor") }

        val imageUrl = extractChannelImageUrl(channel)

        val episodes = mutableListOf<ParsedPodcastEpisode>()
        val children = channel.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && node.nodeName.equals("item", ignoreCase = true)) {
                parseItem(node as Element)?.let { episodes.add(it) }
            }
        }

        return ParsedPodcastFeed(
            title = title,
            author = author,
            imageUrl = imageUrl,
            episodes = episodes
        )
    }

    private fun parseItem(item: Element): ParsedPodcastEpisode? {
        val enclosure = firstDirectChildElement(item, "enclosure") ?: return null
        val audioUrl = enclosure.getAttribute("url").trim()
        if (audioUrl.isBlank()) return null

        val mimeType = enclosure.getAttribute("type").trim()
        val lengthBytes = enclosure.getAttribute("length").trim().toLongOrNull() ?: 0L
        val title = firstDirectChildText(item, "title").ifBlank { "Episode" }
        val guid = firstDirectChildText(item, "guid").ifBlank { audioUrl }
        val pubDate = firstDirectChildText(item, "pubDate")
        val durationRaw = firstDirectChildText(item, "itunes:duration")
        val durationMs = parseDurationMs(durationRaw)

        return ParsedPodcastEpisode(
            guid = guid,
            title = title,
            audioUrl = audioUrl,
            mimeType = mimeType,
            sizeBytes = lengthBytes,
            durationMs = durationMs,
            pubDate = pubDate
        )
    }

    private fun extractChannelImageUrl(channel: Element): String {
        val itunesImage = firstDirectChildElement(channel, "itunes:image")
        val href = itunesImage?.getAttribute("href")?.trim().orEmpty()
        if (href.isNotBlank()) return href

        val imageEl = firstDirectChildElement(channel, "image")
        if (imageEl != null) {
            val url = firstDirectChildText(imageEl, "url")
            if (url.isNotBlank()) return url
        }
        return ""
    }

    private fun firstDirectChildElement(parent: Element, tagName: String): Element? {
        val list = parent.childNodes
        for (i in 0 until list.length) {
            val node = list.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && node.nodeName.equals(tagName, ignoreCase = true)) {
                return node as Element
            }
        }
        return null
    }

    private fun firstDirectChildText(parent: Element, tagName: String): String {
        return firstDirectChildElement(parent, tagName)?.textContent?.trim().orEmpty()
    }

    /**
     * Parses iTunes duration strings: "360", "12:30", or "1:05:22" into milliseconds.
     */
    fun parseDurationMs(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return 0L
        if (!trimmed.contains(':')) {
            val secs = trimmed.toDoubleOrNull() ?: return 0L
            return (secs * 1000.0).toLong().coerceAtLeast(0L)
        }
        val parts = trimmed.split(':').mapNotNull { it.trim().toLongOrNull() }
        val totalSeconds = when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
        return (totalSeconds * 1000L).coerceAtLeast(0L)
    }
}
