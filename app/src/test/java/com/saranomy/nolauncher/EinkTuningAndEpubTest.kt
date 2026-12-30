// molauncher contributors: unit tests for EinkAppRow, EpubMaker, Kaleido 3 R3 pixels, and standby alerts, 2026-12-19. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.app.usage.UsageEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.ZoneId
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
        // External HA history recorded on the same day has 40 min on today-1 and 15 min on today-3
        val extList = MutableList(30) { 0 }
        extList[28] = 40
        extList[26] = 15
        val snap = ReadingStatsRules.buildSnapshot(local, today, extList.joinToString(","), today.toString())

        assertEquals(109, snap.todayMin)
        assertEquals(109 + 40 + 10 + 15, snap.weekMin)
        assertEquals(4, snap.streak)
        assertEquals("0,0,0,15,10,40,109", snap.r7)
        assertEquals(30, snap.r30.split(",").size)
    }

    @Test fun readingStatsDateRolloverDoesNotCarryYesterdayIntoToday() {
        val yesterday = LocalDate.of(2026, 12, 21)
        val today = LocalDate.of(2026, 12, 22)
        val yesterdayCsv = (List(29) { 0 } + listOf(45)).joinToString(",")
        val snap = ReadingStatsRules.mergeDatedSources(
            localR30 = yesterdayCsv,
            localDateIso = yesterday.toString(),
            haR30 = "",
            haDateIso = "",
            today = today
        )
        assertEquals(0, snap.todayMin)
        assertEquals("0,0,0,0,0,45,0", snap.r7)
        assertEquals(1, snap.streak)
    }

    @Test fun readingStatsContinuousSessionExceeds30MinAndSplitsMidnight() {
        val zone = ZoneId.of("Asia/Taipei")
        val day1 = LocalDate.of(2026, 12, 21)
        val day2 = LocalDate.of(2026, 12, 22)
        val startDay1 = day1.atStartOfDay(zone).toInstant().toEpochMilli()
        val endDay2 = day2.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        // 2-hour continuous session from 23:00 on day1 to 01:00 on day2 (explicitly paused)
        val resumeTs = day1.atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
        val pauseTs = day2.atTime(1, 0).atZone(zone).toInstant().toEpochMilli()
        val events = listOf(
            UsageEventSample("com.hyread.reader.v3", UsageEvents.Event.ACTIVITY_RESUMED, resumeTs),
            UsageEventSample("com.hyread.reader.v3", UsageEvents.Event.ACTIVITY_PAUSED, pauseTs)
        )
        val byDay = ReadingStatsRules.accumulateEventsByDay(events, startDay1, endDay2, zone)
        assertEquals(60L * 60_000L, byDay[day1])
        assertEquals(60L * 60_000L, byDay[day2])

        // Unclosed trailing session is capped at 30 minutes
        val unclosedResume = day2.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val nowTs = day2.atTime(13, 0).atZone(zone).toInstant().toEpochMilli()
        val unclosed = ReadingStatsRules.accumulateEventsByDay(
            listOf(UsageEventSample("com.hyread.reader.v3", UsageEvents.Event.ACTIVITY_RESUMED, unclosedResume)),
            startDay1,
            nowTs,
            zone
        )
        assertEquals(ReadingStatsRules.MAX_UNCLOSED_SEGMENT_MS, unclosed[day2])
    }

    @Test fun rootTweaksShellQuoteAndCoverPathValidation() {
        assertEquals("'a'\\''b'", RootTweaks.shellQuote("a'b"))
        assertTrue(RootTweaks.isSafeLocalCoverPath("/data/data/com.moan.momoeinkreader/files/covers/book1.jpg"))
        assertFalse(RootTweaks.isSafeLocalCoverPath("/data/adb/momobook-ha/token"))
        assertFalse(RootTweaks.isSafeLocalCoverPath("/data/data/com.moan.momoeinkreader/../../adb/momobook-ha/token"))
        assertFalse(RootTweaks.isSafeRemoteCoverUrl("http://example.com/cover.jpg"))
        assertFalse(RootTweaks.isSafeRemoteCoverUrl("https://127.0.0.1/secret"))
        assertFalse(RootTweaks.isSafeRemoteCoverUrl("https://192.168.1.10/cover.jpg"))
    }

    @Test fun readingStatsStreakPreservesYesterdayWhenTodayPending() {
        val days = listOf(0, 0, 10, 20, 15, 0) // today = 0, yesterday..3 days ago >= 5
        assertEquals(3, ReadingStatsRules.computeStreak(days))

        val broken = listOf(10, 20, 0, 0) // yesterday = 0 breaks streak
        assertEquals(0, ReadingStatsRules.computeStreak(broken))

        // Long HA streak (> 30 days) verified against actual last qualifying day
        val today = LocalDate.of(2026, 12, 22)
        val haAll30 = List(30) { 10 }.joinToString(",")
        val haTodayZeroYest10 = (List(29) { 10 } + listOf(0)).joinToString(",")
        val haYestZeroPrev10 = (List(28) { 10 } + listOf(0, 0)).joinToString(",")

        // Same-day HA already counted today -> keep 45
        assertEquals(45, ReadingStatsRules.resolveEffectiveStreak(30, 45, haAll30, "2026-12-22", today, 20))
        // Same-day HA carried over yesterday (HA today=0) while local today=10 -> extend to 46
        assertEquals(46, ReadingStatsRules.resolveEffectiveStreak(30, 45, haTodayZeroYest10, "2026-12-22", today, 10))
        // Yesterday HA qualified on yesterday -> today=10 extends to 46, today=0 keeps 45
        assertEquals(46, ReadingStatsRules.resolveEffectiveStreak(30, 45, haAll30, "2026-12-21", today, 10))
        assertEquals(45, ReadingStatsRules.resolveEffectiveStreak(30, 45, haAll30, "2026-12-21", today, 0))
        // Yesterday HA had 0 on yesterday (carried over from 2 days ago) -> streak broken, do NOT carry 45
        assertEquals(1, ReadingStatsRules.resolveEffectiveStreak(1, 45, haTodayZeroYest10, "2026-12-21", today, 10))
        assertEquals(1, ReadingStatsRules.resolveEffectiveStreak(1, 45, haYestZeroPrev10, "2026-12-22", today, 10))
        // Gap >= 2 days -> do not carry
        assertEquals(30, ReadingStatsRules.resolveEffectiveStreak(30, 45, haAll30, "2026-12-19", today, 10))

        // 7-day-only HA update preserves older 23 days
        val oldHa = (List(23) { 20 } + List(7) { 5 }).joinToString(",")
        val overlaid = ReadingStatsRules.overlayR7OntoHaR30(oldHa, "2026-12-22", "1,2,3,4,5,6,7", today)
        val nums = ReadingStatsRules.parseCsvMinutes(overlaid, 30)
        assertEquals(20, nums[0])
        assertEquals(20, nums[22])
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), nums.takeLast(7))
    }

    @Test fun colorTuningPresetsAndStepClampingWork() {
        val balanced = EinkController.COLOR_PRESETS.first { it.id == "no_backlight" }
        assertEquals(85, balanced.saturation)
        assertEquals(64, balanced.luminance)
        assertEquals(68, balanced.depth)

        val state = ColorSettingsState(saturation = 85, luminance = 64, depth = 68)
        assertTrue(state.matches(balanced))
        assertFalse(state.matches(EinkController.COLOR_PRESETS.first { it.id == "factory" }))

        assertEquals(0, EinkController.stepColorValue(2, -5))
        assertEquals(100, EinkController.stepColorValue(98, 5))
        assertEquals(86, EinkController.stepColorValue(85, 1))
    }
}
