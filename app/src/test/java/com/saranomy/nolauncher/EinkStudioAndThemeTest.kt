// molauncher contributors: unit tests for Atkinson/16-gray dithering, Code39/Code128/QR, KOReader parser, and Theme 4/5 rules, 2026-12-25. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EinkStudioAndThemeTest {
    @Test fun atkinsonDitherProducesPureBinaryAndClipsNearWhite() {
        val w = 16
        val h = 4
        val gray = IntArray(w * h) { idx ->
            if (idx % w < 4) 252 else (idx * 7) % 240
        }
        val out = EinkImageProcessor.atkinsonDitherPixels(gray, w, h, whiteClip = 250)
        assertEquals(w * h, out.size)
        for (i in out.indices) {
            assertTrue("Expected 0 or 255, got ${out[i]}", out[i] == 0 || out[i] == 255)
            if (gray[i] >= 250) {
                assertEquals(255, out[i])
            }
        }
    }

    @Test fun grayscale16DitherQuantizesToValidLevels() {
        val w = 16
        val h = 4
        val gray = IntArray(w * h) { (it * 13) % 256 }
        val out = EinkImageProcessor.grayscale16DitherPixels(gray, w, h)
        assertEquals(w * h, out.size)
        for (v in out) {
            assertTrue(v in 0..255)
            assertEquals(0, v % 17)
        }
    }

    @Test fun code39ValidatesTaiwanCarrierAndEncodesModules() {
        assertEquals("/ABC123+", EinkBarcodeEngine.validateTwCarrier(" /abc 123+ "))
        assertNull(EinkBarcodeEngine.validateTwCarrier("ABC12345"))
        assertNull(EinkBarcodeEngine.validateTwCarrier("/SHORT"))

        val encoded = EinkBarcodeEngine.encodeCode39("/ABC123+")
        assertNotNull(encoded)
        assertEquals("code39", encoded!!.symbology)
        // 10 characters (* + 8 chars + *) * 15 modules + 9 inter-char gaps = 159
        assertEquals(159, encoded.symbolModules)
    }

    @Test fun code128EncodesNumericAndTextPayloads() {
        val c128 = EinkBarcodeEngine.encodeCode128("0912345678")
        assertNotNull(c128)
        assertEquals("code128", c128!!.symbology)
        assertTrue(c128.bars.isNotEmpty())
        assertNull(EinkBarcodeEngine.encodeCode128("中文不支援"))
    }

    @Test fun qrCodeEncodesUrlWithValidFinderPatterns() {
        val qr = EinkBarcodeEngine.encodeQrCode("https://github.com/tbdavid2019/moobook-888-launcher")
        assertNotNull(qr)
        assertTrue(qr!!.size >= 21)
        // Top-left finder pattern center (3,3) and outer ring (0,0) must be dark, (1,1) white
        assertTrue(qr.isDark(0, 0))
        assertFalse(qr.isDark(1, 1))
        assertTrue(qr.isDark(3, 3))
        // Bottom-left dark module (size - 8, 8)
        assertTrue(qr.isDark(qr.size - 8, 8))
    }

    @Test fun koreaderLuaParserExtractsLatestHighlight() {
        val sampleLua = """
            return {
                ["doc_props"] = {
                    ["title"] = "思考的技術",
                    ["authors"] = "大前研一",
                },
                ["annotations"] = {
                    [1] = {
                        ["chapter"] = "第一章",
                        ["datetime"] = "2026-12-20 10:00:00",
                        ["text"] = "舊的劃線內容",
                    },
                    [2] = {
                        ["chapter"] = "第三章",
                        ["datetime"] = "2026-12-25 08:30:00",
                        ["note"] = "要記下來",
                        ["text"] = "真正的洞見來自現場觀察。",
                    },
                },
            }
        """.trimIndent()
        val parsed = KoreaderHighlightParser.parseLatestHighlight(sampleLua)
        assertNotNull(parsed)
        assertEquals("思考的技術", parsed!!.bookTitle)
        assertEquals("大前研一", parsed.author)
        assertEquals("第三章", parsed.chapter)
        assertEquals("要記下來", parsed.note)
        assertEquals("真正的洞見來自現場觀察。", parsed.quote)
    }

    @Test fun workstationMemoJsonAndBookshelfClassificationWork() {
        val memos = listOf(
            MemoItem("m1", "買咖啡豆", done = false, createdAt = 100L),
            MemoItem("m2", "看完第三章", done = true, createdAt = 200L)
        )
        val encoded = WorkstationStore.encodeMemosJson(memos)
        val decoded = WorkstationStore.parseMemosJson(encoded)
        assertEquals(memos, decoded)

        val apps = listOf(
            "com.moan.momoeinkreader" to "momoBOOK",
            "com.hyread.reader.v3" to "HyRead",
            "com.aurora.store" to "Aurora Store",
            "com.android.settings" to "設定",
            "com.example.podcast" to "Podcast"
        )
        val classified = BookshelfRules.classify(
            allApps = apps,
            recentPackages = listOf("com.hyread.reader.v3", "com.android.settings"),
            pkgOf = { it.first },
            labelOf = { it.second }
        )
        assertEquals(listOf("com.moan.momoeinkreader", "com.hyread.reader.v3"), classified.reading.map { it.first })
        assertEquals(listOf("com.aurora.store", "com.android.settings", "com.example.podcast"), classified.tools.map { it.first })
        assertEquals(listOf("com.hyread.reader.v3", "com.android.settings"), classified.recent.map { it.first })
    }
}
