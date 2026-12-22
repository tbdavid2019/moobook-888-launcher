// molauncher contributors: unit tests for EinkAppRow, EpubMaker, Kaleido 3 R3 pixels, and standby alerts, 2026-12-19. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

class EinkTuningAndEpubTest {
    @Test fun einkAppRowEncodeDecodeAndDescribe() {
        val row = EinkAppRow(pkg = "com.hyread.reader.v3", dpi = 270, dpiOn = 1, refresh = 2, freq = 10, refreshOn = 1)
        val encoded = row.encode()
        assertEquals("270 1 2 10 1", encoded)
        assertEquals(row, EinkAppRow.decode("com.hyread.reader.v3", encoded))
        assertEquals("快速 · 每 10 頁全刷 · DPI 270", row.describe(PanelType.COLOR))
    }

    @Test fun epubMakerProducesValidEpub2WithXmlEscaping() {
        val bytes = EpubMaker.make("測試 & 書名 <1>", "測試 & 書名 <1>\n第一段內容 \"引號\"\n\n第二段")
        val entries = linkedMapOf<String, ByteArray>()
        var firstMethod: Int? = null
        var firstName: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (firstName == null) {
                    firstName = entry.name
                    firstMethod = entry.method
                }
                entries[entry.name] = zis.readBytes()
            }
        }
        assertEquals("mimetype", firstName)
        assertEquals(ZipEntry.STORED, firstMethod)
        assertEquals("application/epub+zip", String(entries.getValue("mimetype"), StandardCharsets.US_ASCII))
        assertTrue(entries.containsKey("META-INF/container.xml"))
        assertTrue(entries.containsKey("content.opf"))
        assertTrue(entries.containsKey("toc.ncx"))
        val xhtml = String(entries.getValue("text.xhtml"), StandardCharsets.UTF_8)
        assertTrue(xhtml.contains("xml:lang=\"zh-TW\""))
        assertTrue(xhtml.contains("<h2>測試 &amp; 書名 &lt;1&gt;</h2>"))
        assertTrue(xhtml.contains("<p>第一段內容 &quot;引號&quot;</p>"))
    }

    @Test fun kaleido3R3PreservesPureBlackAndNeutralGray() {
        val black = -0x1000000 // #FF000000
        val gray = -0x7f7f80   // #FF808080 (128,128,128)
        val white = -0x1       // #FFFFFFFF
        val pixels = intArrayOf(
            black, gray, white,
            black, gray, white,
            black, gray, white
        )
        EinkImageProcessor.applyKaleido3R3Pixels(pixels, 3, 3)

        // Zero black-level lift: pure black remains pure black
        assertEquals(black, pixels[0])
        assertEquals(black, pixels[3])
        assertEquals(black, pixels[6])

        // Neutral gray stays gray (no chroma fringing: R == G == B)
        val c = pixels[4]
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        assertTrue("Expected near-neutral gray but got ($r,$g,$b)", kotlin.math.abs(r - b) <= 1 && kotlin.math.abs(g - b) <= 1)
    }

    @Test fun standbyAlertTextExtractsBangPrefixedItems() {
        val alert = ReadingStandbyRenderer.alertText("畜舍", "溫度 24°C　　!CO₂ 2800 ppm|風扇 運轉　　!VPN 斷線")
        assertEquals("畜舍：CO₂ 2800 ppm、VPN 斷線", alert)
        assertEquals("", ReadingStandbyRenderer.alertText("畜舍", "溫度 24°C　　濕度 60%"))
    }

    @Test fun readingStatsRulesBuildMergeAndStreak() {
        val today = LocalDate.of(2026, 12, 22)
        val local = mapOf(
            today to 109L * 60_000L,
            today.minusDays(1) to 25L * 60_000L,
            today.minusDays(2) to 10L * 60_000L
        )
        // External HA history has 40 min on today-1 (higher than local 25) and 15 min on today-3
        val extList = MutableList(30) { 0 }
        extList[28] = 40
        extList[26] = 15
        val snap = ReadingStatsRules.buildSnapshot(local, today, extList.joinToString(","))

        assertEquals(109, snap.todayMin)
        assertEquals(109 + 40 + 10 + 15, snap.weekMin)
        assertEquals(4, snap.streak)
        assertEquals("0,0,0,15,10,40,109", snap.r7)
        assertEquals(30, snap.r30.split(",").size)
    }

    @Test fun readingStatsStreakPreservesYesterdayWhenTodayPending() {
        val days = listOf(0, 0, 10, 20, 15, 0) // today = 0, yesterday..3 days ago >= 5
        assertEquals(3, ReadingStatsRules.computeStreak(days))

        val broken = listOf(10, 20, 0, 0) // yesterday = 0 breaks streak
        assertEquals(0, ReadingStatsRules.computeStreak(broken))
    }
}
