// molauncher contributors: added Morning RSS Digest -> EPUB 2 generator for offline E-Ink reading, 2026-12-26. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class RssPresetFeed(
    val id: String,
    val title: String,
    val url: String
)

data class RssArticle(
    val title: String,
    val link: String = "",
    val pubDate: String = "",
    val summary: String = ""
)

object MorningRssEpubBuilder {
    val PRESET_FEEDS = listOf(
        RssPresetFeed("cna", "中央社即時新聞", "https://feeds.feedburner.com/rsscna/lifehealth"),
        RssPresetFeed("pts", "公視新聞網", "https://news.pts.org.tw/xml/newsfeed.xml"),
        RssPresetFeed("bbc", "BBC 中文", "https://feeds.bbci.co.uk/zhongwen/trad/rss.xml"),
        RssPresetFeed("pansci", "PanSci 泛科學", "https://pansci.asia/feed")
    )

    private const val MAX_FEED_BYTES = 1_500_000
    private val HTML_TAG = Regex("""<[^>]+>""")
    private val WHITESPACE_COLLAPSE = Regex("""\s+""")

    fun stripHtmlSummary(raw: String, maxChars: Int = 900): String {
        val unescaped = raw
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        val noTags = HTML_TAG.replace(unescaped, " ")
        val cleaned = WHITESPACE_COLLAPSE.replace(noTags, " ").trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars) + "…"
    }

    fun parseFeedXml(xml: String, maxItems: Int = 18): List<RssArticle> {
        if (xml.isBlank()) return emptyList()
        return runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xml.trimStart())))
            val items = doc.getElementsByTagName("item")
            val entries = if (items.length > 0) items else doc.getElementsByTagName("entry")
            val articles = mutableListOf<RssArticle>()
            for (i in 0 until entries.length) {
                if (articles.size >= maxItems) break
                val node = entries.item(i) as? Element ?: continue
                val title = firstChildText(node, "title")
                val cleanTitle = stripHtmlSummary(title, maxChars = 140)
                if (cleanTitle.isEmpty()) continue
                var link = firstChildText(node, "link")
                if (link.isBlank()) {
                    val linkNodes = node.getElementsByTagName("link")
                    for (j in 0 until linkNodes.length) {
                        val el = linkNodes.item(j) as? Element ?: continue
                        val href = el.getAttribute("href").trim()
                        if (href.isNotEmpty()) {
                            link = href
                            break
                        }
                    }
                }
                val pubDate = firstChildText(node, "pubDate", "published", "updated", "date")
                val encoded = firstChildText(node, "encoded")
                val desc = firstChildText(node, "description", "summary", "content")
                val rawSummary = if (encoded.length >= desc.length) encoded else desc
                articles += RssArticle(
                    title = cleanTitle,
                    link = link.trim(),
                    pubDate = pubDate.trim(),
                    summary = stripHtmlSummary(rawSummary)
                )
            }
            articles
        }.getOrDefault(emptyList())
    }

    private fun firstChildText(parent: Element, vararg localNames: String): String {
        val children = parent.childNodes
        for (target in localNames) {
            for (i in 0 until children.length) {
                val el = children.item(i) as? Element ?: continue
                val name = el.localName ?: el.tagName.substringAfter(':')
                if (name.equals(target, ignoreCase = true)) {
                    val text = el.textContent?.trim().orEmpty()
                    if (text.isNotEmpty()) return text
                }
            }
        }
        return ""
    }

    fun fetchFeedArticles(feedUrl: String, maxItems: Int = 18): List<RssArticle> {
        val deadlineMs = System.currentTimeMillis() + 18_000L
        var currentUrl = feedUrl.trim()
        for (hop in 0..3) {
            val (url, pinnedAddr) = RootTweaks.resolveSafeRemoteAddress(currentUrl) ?: return emptyList()
            val remainingMs = (deadlineMs - System.currentTimeMillis()).toInt()
            if (remainingMs <= 500) return emptyList()
            val conn = (url.openConnection() as? javax.net.ssl.HttpsURLConnection) ?: return emptyList()
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = minOf(8_000, remainingMs)
                conn.readTimeout = minOf(10_000, remainingMs)
                conn.setRequestProperty("User-Agent", "momoBOOK-molauncher/1.0")
                conn.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                val defaultFactory = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()
                val targetHost = url.host
                val targetPort = if (url.port > 0) url.port else 443
                conn.sslSocketFactory = object : javax.net.ssl.SSLSocketFactory() {
                    override fun getDefaultCipherSuites(): Array<String> = defaultFactory.defaultCipherSuites
                    override fun getSupportedCipherSuites(): Array<String> = defaultFactory.supportedCipherSuites
                    private fun connectPinned(): java.net.Socket {
                        val raw = java.net.Socket()
                        raw.connect(java.net.InetSocketAddress(pinnedAddr, targetPort), minOf(8_000, remainingMs))
                        return defaultFactory.createSocket(raw, targetHost, targetPort, true)
                    }
                    override fun createSocket(s: java.net.Socket?, host: String?, port: Int, autoClose: Boolean): java.net.Socket =
                        defaultFactory.createSocket(s, targetHost, port, autoClose)
                    override fun createSocket(host: String?, port: Int): java.net.Socket = connectPinned()
                    override fun createSocket(host: String?, port: Int, localHost: java.net.InetAddress?, localPort: Int): java.net.Socket = connectPinned()
                    override fun createSocket(host: java.net.InetAddress?, port: Int): java.net.Socket = connectPinned()
                    override fun createSocket(address: java.net.InetAddress?, port: Int, localAddress: java.net.InetAddress?, localPort: Int): java.net.Socket = connectPinned()
                }
                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (loc.isEmpty()) return emptyList()
                    currentUrl = URL(url, loc).toString()
                    continue
                }
                if (code !in 200..299) return emptyList()
                val bytes = conn.inputStream.use { input ->
                    val bo = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        if (System.currentTimeMillis() > deadlineMs) return emptyList()
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_FEED_BYTES) break
                        bo.write(buf, 0, n)
                    }
                    bo.toByteArray()
                }
                return parseFeedXml(String(bytes, StandardCharsets.UTF_8), maxItems = maxItems)
            } finally {
                conn.disconnect()
            }
        }
        return emptyList()
    }

    fun buildEpub(feedTitle: String, articles: List<RssArticle>, date: LocalDate = LocalDate.now()): ByteArray {
        val cleanFeed = feedTitle.trim().ifEmpty { "每日晨報" }
        val bookTitle = "$cleanFeed · $date"
        val escBookTitle = escapeXml(bookTitle)
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z ->
            val mimetype = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII)
            z.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            })
            z.write(mimetype)
            z.closeEntry()

            putUtf8(
                z,
                "META-INF/container.xml",
                "<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
                    "<rootfiles><rootfile full-path=\"content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>"
            )

            putUtf8(
                z,
                "content.opf",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?><package xmlns=\"http://www.idpf.org/opf\" version=\"2.0\" unique-identifier=\"id\">" +
                    "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" +
                    "<dc:title>$escBookTitle</dc:title><dc:creator>${escapeXml(cleanFeed)}</dc:creator>" +
                    "<dc:language>zh-TW</dc:language><dc:identifier id=\"id\">urn:uuid:${UUID.randomUUID()}</dc:identifier>" +
                    "</metadata>" +
                    "<manifest><item id=\"t\" href=\"digest.xhtml\" media-type=\"application/xhtml+xml\"/>" +
                    "<item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/></manifest>" +
                    "<spine toc=\"ncx\"><itemref idref=\"t\"/></spine></package>"
            )

            val navPoints = StringBuilder()
            val body = StringBuilder()
            body.append("<h1>$escBookTitle</h1>")
            articles.forEachIndexed { idx, art ->
                val secId = "art${idx + 1}"
                val escArtTitle = escapeXml(art.title)
                navPoints.append("<navPoint id=\"$secId\" playOrder=\"${idx + 1}\"><navLabel><text>$escArtTitle</text></navLabel><content src=\"digest.xhtml#$secId\"/></navPoint>")
                body.append("<h2 id=\"$secId\">${idx + 1}. $escArtTitle</h2>")
                if (art.pubDate.isNotBlank()) {
                    body.append("<p class=\"meta\">${escapeXml(art.pubDate)}</p>")
                }
                if (art.summary.isNotBlank()) {
                    body.append("<p>${escapeXml(art.summary)}</p>")
                }
                if (art.link.isNotBlank()) {
                    body.append("<p class=\"link\">原文：${escapeXml(art.link)}</p>")
                }
                body.append("<hr/>")
            }

            putUtf8(
                z,
                "toc.ncx",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?><ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\">" +
                    "<head/><docTitle><text>$escBookTitle</text></docTitle><navMap>$navPoints</navMap></ncx>"
            )

            putUtf8(
                z,
                "digest.xhtml",
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                    "<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.1//EN\" \"http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd\">" +
                    "<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"zh-TW\"><head><title>$escBookTitle</title>" +
                    "<style>body{line-height:1.7;margin:5%}h1{font-size:1.35em;border-bottom:2px solid #000;padding-bottom:.3em}h2{font-size:1.15em;margin-top:1.2em}p{margin:0.6em 0;text-align:justify}p.meta,p.link{font-size:0.85em}hr{border:none;border-top:1px solid #888;margin:1.2em 0}</style>" +
                    "</head><body>$body</body></html>"
            )
        }
        return bo.toByteArray()
    }

    private fun putUtf8(z: ZipOutputStream, name: String, text: String) {
        z.putNextEntry(ZipEntry(name))
        z.write(text.toByteArray(StandardCharsets.UTF_8))
        z.closeEntry()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
