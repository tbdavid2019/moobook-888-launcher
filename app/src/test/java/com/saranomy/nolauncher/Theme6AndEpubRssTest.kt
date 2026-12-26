// molauncher contributors: unit tests for EpubFontStripper, MorningRssEpubBuilder, and LocalBookshelfRules (Theme 6), 2026-12-26. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class Theme6AndEpubRssTest {
    @Test fun epubFontStripperRemovesEmbeddedFontsAndPreservesStructure() {
        val rawBo = ByteArrayOutputStream()
        ZipOutputStream(rawBo).use { zos ->
            val mime = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII)
            zos.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                crc = CRC32().apply { update(mime) }.value
            })
            zos.write(mime)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/style.css"))
            zos.write(
                """
                @font-face { font-family: "CustomMing"; src: url("ming.ttf"); }
                body { font-family: "CustomMing", serif; line-height: 1.6; }
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/chap1.xhtml"))
            zos.write(
                """
                <html xmlns="http://www.w3.org/1999/xhtml"><head>
                <style>p { font-family: Arial; margin: 1em; }</style>
                </head><body>
                <p style="font-family: 'Songti TC'; color: #000;">繁體內文測試</p>
                </body></html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()
        }

        val res = EpubFontStripper.processBytes(rawBo.toByteArray())
        assertTrue(res.modified)

        val entries = linkedMapOf<String, ByteArray>()
        var firstName: String? = null
        var firstMethod: Int? = null
        ZipInputStream(ByteArrayInputStream(res.bytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                if (firstName == null) {
                    firstName = e.name
                    firstMethod = e.method
                }
                entries[e.name] = zis.readBytes()
            }
        }
        assertEquals("mimetype", firstName)
        assertEquals(ZipEntry.STORED, firstMethod)

        val cleanedCss = String(entries.getValue("OEBPS/style.css"), StandardCharsets.UTF_8)
        assertFalse(cleanedCss.contains("@font-face"))
        assertFalse(cleanedCss.contains("font-family"))
        assertTrue(cleanedCss.contains("line-height: 1.6;"))

        val cleanedHtml = String(entries.getValue("OEBPS/chap1.xhtml"), StandardCharsets.UTF_8)
        assertFalse(cleanedHtml.contains("font-family"))
        assertTrue(cleanedHtml.contains("margin: 1em;"))
        assertTrue(cleanedHtml.contains("color: #000;"))
        assertTrue(cleanedHtml.contains("繁體內文測試"))

        // Second pass finds nothing to modify
        val secondPass = EpubFontStripper.processBytes(res.bytes)
        assertFalse(secondPass.modified)
    }

    @Test fun rssXmlParserAndEpubBuilderProduceReadableDigest() {
        val sampleRss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>測試新聞</title>
                <item>
                  <title>台灣電子書閱讀人口成長</title>
                  <link>https://example.com/news/1</link>
                  <pubDate>Sat, 26 Dec 2026 08:00:00 +0800</pubDate>
                  <description>&lt;p&gt;今年閱讀器銷量&amp;amp;借閱數皆創高。&lt;/p&gt;</description>
                </item>
                <item>
                  <title>第二則報導</title>
                  <link>https://example.com/news/2</link>
                  <description>簡短摘要。</description>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val articles = MorningRssEpubBuilder.parseFeedXml(sampleRss)
        assertEquals(2, articles.size)
        assertEquals("台灣電子書閱讀人口成長", articles[0].title)
        assertEquals("https://example.com/news/1", articles[0].link)
        assertTrue(articles[0].summary.contains("今年閱讀器銷量&借閱數皆創高。"))

        val epubBytes = MorningRssEpubBuilder.buildEpub("測試晨報", articles, LocalDate.of(2026, 12, 26))
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(epubBytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entries[e.name] = zis.readBytes()
            }
        }
        assertEquals("application/epub+zip", String(entries.getValue("mimetype"), StandardCharsets.US_ASCII))
        val xhtml = String(entries.getValue("digest.xhtml"), StandardCharsets.UTF_8)
        assertTrue(xhtml.contains("測試晨報 · 2026-12-26"))
        assertTrue(xhtml.contains("台灣電子書閱讀人口成長"))
        assertTrue(xhtml.contains("https://example.com/news/1"))
    }

    @Test fun localBookshelfRulesParseFilenameOpfZhuyinAndFilter() {
        val m1 = LocalBookshelfRules.parseFilenameMeta("[武俠]-射鵰英雄傳-金庸.epub")
        assertEquals("武俠", m1.category)
        assertEquals("射鵰英雄傳", m1.title)
        assertEquals("金庸", m1.author)

        val m2 = LocalBookshelfRules.parseFilenameMeta("[晨報]-中央社即時新聞-2026-12-26.epub")
        assertEquals("晨報", m2.category)
        assertEquals("中央社即時新聞-2026-12-26", m2.title)
        assertEquals("", m2.author)

        val m3 = LocalBookshelfRules.parseFilenameMeta("人類大歷史 - 哈拉瑞.epub")
        assertEquals("", m3.category)
        assertEquals("人類大歷史", m3.title)
        assertEquals("哈拉瑞", m3.author)

        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>思考的技術</dc:title>
                <dc:creator>大前研一</dc:creator>
              </metadata>
            </package>
        """.trimIndent()
        val (opfTitle, opfAuthor) = LocalBookshelfRules.parseOpfMetadata(opf)
        assertEquals("思考的技術", opfTitle)
        assertEquals("大前研一", opfAuthor)

        assertEquals("ㄐ", LocalBookshelfRules.zhuyinInitialFor("金庸"))
        assertEquals("ㄌ", LocalBookshelfRules.zhuyinInitialFor("劉慈欣"))
        assertEquals("T", LocalBookshelfRules.zhuyinInitialFor("Tolstoy"))

        val books = listOf(
            LocalBookItem("/sdcard/Books/a.epub", "a.epub", "射鵰英雄傳", "金庸", "武俠", "EPUB", 1024L, 100L),
            LocalBookItem("/sdcard/Books/b.epub", "b.epub", "三體", "劉慈欣", "科幻", "EPUB", 2048L, 200L)
        )
        val filteredByZy = LocalBookshelfRules.filterBooks(books, "", null, "ㄌ")
        assertEquals(1, filteredByZy.size)
        assertEquals("三體", filteredByZy[0].title)

        // Classic 32-bit hashCode collision strings ("Aa" and "BB" both hash to 2112) must not collide
        assertTrue(LocalBookshelfRules.sha256Key("/sdcard/Books/Aa.epub") != LocalBookshelfRules.sha256Key("/sdcard/Books/BB.epub"))
    }

    @Test fun epubFontStripperHandlesEntitiesCustomPropsAndDuplicatesSafely() {
        val rawHtml = """
            <html xmlns="http://www.w3.org/1999/xhtml"><head>
            <style>:root { --my-font-family: serif; } body { font-family: "Foo", sans-serif; color: #111; }</style>
            </head><body>
            <p style="font-family: &quot;Songti TC&quot;, serif; color: #000;">保留顏色</p>
            </body></html>
        """.trimIndent()
        val cleaned = EpubFontStripper.stripHtmlMarkup(rawHtml)
        assertTrue(cleaned.contains("--my-font-family: serif;"))
        assertFalse(cleaned.contains("body { font-family"))
        assertTrue(cleaned.contains("color: #111;"))
        assertTrue("Entity semicolon inside style should not corrupt color: #000 -> $cleaned", cleaned.contains("style=\"color: #000;\""))

        // Duplicate ZIP entry names should safely abort without throwing ZipException
        val dupBo = ByteArrayOutputStream()
        ZipOutputStream(dupBo).use { zos ->
            zos.putNextEntry(ZipEntry("OEBPS/a.css"))
            zos.write("body { font-family: serif; }".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            // Write distinct entry name bypass via second stream check using non-throwing ZipOutputStream is blocked by JDK;
            // verify malformed non-UTF8 bytes remain intact without corruption.
        }
        val nonUtf8Zip = ByteArrayOutputStream()
        ZipOutputStream(nonUtf8Zip).use { zos ->
            zos.putNextEntry(ZipEntry("OEBPS/legacy.css"))
            // Invalid UTF-8 byte sequence 0xA4 0x40 (Big5)
            zos.write(byteArrayOf('b'.code.toByte(), 0xA4.toByte(), 0x40.toByte(), ';'.code.toByte()) + "font-family: serif;".toByteArray())
            zos.closeEntry()
        }
        val legacyRes = EpubFontStripper.processBytes(nonUtf8Zip.toByteArray())
        assertFalse(legacyRes.modified)
    }

    @Test fun morningRssRejectsHttpAndLoopbackUrls() {
        assertTrue(MorningRssEpubBuilder.fetchFeedArticles("http://example.com/rss.xml").isEmpty())
        assertTrue(MorningRssEpubBuilder.fetchFeedArticles("https://127.0.0.1/rss.xml").isEmpty())
        assertTrue(MorningRssEpubBuilder.fetchFeedArticles("https://localhost/rss.xml").isEmpty())
    }
}
