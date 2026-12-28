// molauncher contributors: added for 888theme multi-theme launcher tests, 2026-12-17. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HomeTheme888Test {
    @Test fun registryResolvesClassicByDefaultAndSupportsProphetAndRoc() {
        assertEquals(HomeThemeRegistry.ID_CLASSIC, HomeThemeRegistry.resolve(null).id)
        assertEquals(HomeThemeRegistry.ID_CLASSIC, HomeThemeRegistry.resolve("unknown").id)

        val prophet = HomeThemeRegistry.resolve(HomeThemeRegistry.ID_DAILY_PROPHET)
        assertEquals(2, prophet.order)
        assertTrue(prophet.defaultFullscreen)

        val roc = HomeThemeRegistry.resolve(HomeThemeRegistry.ID_ROC_CALENDAR)
        assertEquals(3, roc.order)
        assertFalse(roc.defaultFullscreen)

        val ws = HomeThemeRegistry.resolve(HomeThemeRegistry.ID_WORKSTATION)
        assertEquals(4, ws.order)
        assertFalse(ws.defaultFullscreen)

        val bs = HomeThemeRegistry.resolve(HomeThemeRegistry.ID_BOOKSHELF)
        assertEquals(5, bs.order)
        assertFalse(bs.defaultFullscreen)

        val authorShelf = HomeThemeRegistry.resolve(HomeThemeRegistry.ID_AUTHOR_SHELF)
        assertEquals(6, authorShelf.order)
        assertFalse(authorShelf.defaultFullscreen)

        assertFalse(HomeThemeRegistry.resolve(HomeThemeRegistry.ID_CLASSIC).defaultFullscreen)
    }

    @Test fun seasonEditionCoversAllTwelveMonths() {
        val expected = mapOf(
            1 to "WINTER EDITION",
            2 to "WINTER EDITION",
            3 to "SPRING EDITION",
            4 to "SPRING EDITION",
            5 to "SPRING EDITION",
            6 to "SUMMER EDITION",
            7 to "SUMMER EDITION",
            8 to "SUMMER EDITION",
            9 to "AUTUMN EDITION",
            10 to "AUTUMN EDITION",
            11 to "AUTUMN EDITION",
            12 to "WINTER EDITION"
        )
        for ((month, label) in expected) {
            assertEquals("Month $month", label, DailyProphetRules.seasonEdition(month))
        }
    }

    @Test fun englishMonthDayFormatsInUppercase() {
        assertEquals("DEC 14", DailyProphetRules.englishMonthDay(LocalDate.of(2026, 12, 14)))
    }

    @Test fun quoteCyclesSafelyAcrossPositiveNegativeAndIntExtremes() {
        val first = DailyProphetRules.quoteFor(1, 0)
        val next = DailyProphetRules.quoteFor(1, 1)
        val wrapped = DailyProphetRules.quoteFor(1, DailyProphetRules.QUOTES.size)
        assertNotEquals(first, next)
        assertEquals(first, wrapped)
        assertTrue(DailyProphetRules.quoteFor(0, -1).isNotBlank())
        assertTrue(DailyProphetRules.quoteFor(365, Int.MAX_VALUE).isNotBlank())
        assertTrue(DailyProphetRules.quoteFor(1, Int.MIN_VALUE).isNotBlank())
    }

    @Test fun initialSlotsRespectInstalledLimitNineAndKeepClassicOrderFirst() {
        val installed = setOf(
            "org.koreader.launcher",
            "com.bilingify.readest",
            "com.android.vending",
            "org.localsend.localsend_app",
            "com.topjohnwu.magisk",
            "com.android.settings",
            "com.example.a",
            "com.example.b",
            "com.example.c",
            "com.example.d"
        )
        val classic = listOf("com.example.d", "org.koreader.launcher", "com.not.installed")
        val slots = DailyProphetRules.initialSlots(installed, classic)
        assertEquals(9, slots.size)
        assertEquals("com.example.d", slots[0])
        assertEquals("org.koreader.launcher", slots[1])
        assertFalse("com.not.installed" in slots)
    }

    @Test fun defaultIconAndSubtitleMatchKnownPackagesAndActions() {
        assertEquals("魔法總覽", DailyProphetRules.defaultSubtitle(ProphetActions.ALL_APPS, "全部 App"))
        assertEquals(ProphetIconKey.CASTLE, DailyProphetRules.defaultIconKey(ProphetActions.ALL_APPS, "全部 App"))
        assertEquals("系統設定", DailyProphetRules.defaultSubtitle("com.android.settings", "設定"))
        assertEquals(ProphetIconKey.GEAR_SUN, DailyProphetRules.defaultIconKey("com.android.settings", "設定"))
        assertEquals("飛路傳書", DailyProphetRules.defaultSubtitle("org.localsend.localsend_app", "LocalSend"))
        assertEquals(ProphetIconKey.COMPASS, DailyProphetRules.defaultIconKey("org.localsend.localsend_app", "LocalSend"))
    }

    @Test fun fontChoiceResolvesSafelyWithSystemDefault() {
        assertEquals(AppFontChoice.SYSTEM, AppFontChoice.resolve(null))
        assertEquals(AppFontChoice.SYSTEM, AppFontChoice.resolve("unknown_font"))
        assertEquals(AppFontChoice.HUNINN, AppFontChoice.resolve("huninn"))
        assertEquals(AppFontChoice.IANSUI, AppFontChoice.resolve("iansui"))
        assertEquals(AppFontChoice.CUSTOM, AppFontChoice.resolve("custom"))
    }

    @Test fun customFontCatalogScansValidFontsAndDeduplicates() {
        val dirA = java.nio.file.Files.createTempDirectory("fonts_a").toFile()
        val dirB = java.nio.file.Files.createTempDirectory("fonts_b").toFile()
        try {
            val otf = java.io.File(dirA, "777jf金萱那提2.0半糖-twp.otf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val ttf = java.io.File(dirB, "AlphaFont.ttf").apply { writeBytes(byteArrayOf(4, 5)) }
            java.io.File(dirA, "empty.ttf").writeBytes(byteArrayOf())
            java.io.File(dirA, "notes.txt").writeText("ignored")

            val list = LocalCustomFontCatalog.listCustomFonts(listOf(dirA.absolutePath, dirA.absolutePath, dirB.absolutePath))
            assertEquals(listOf("777jf金萱那提2.0半糖-twp", "AlphaFont"), list.map { it.displayName })
            assertEquals(otf.absolutePath, LocalCustomFontCatalog.resolveReadableFontFile(otf.absolutePath)?.absolutePath)
            assertEquals(ttf.absolutePath, LocalCustomFontCatalog.resolveReadableFontFile(ttf.absolutePath)?.absolutePath)
            assertEquals(null, LocalCustomFontCatalog.resolveReadableFontFile(java.io.File(dirA, "empty.ttf").absolutePath))
            assertEquals(null, LocalCustomFontCatalog.resolveReadableFontFile(java.io.File(dirA, "notes.txt").absolutePath))
            assertEquals("777jf金萱那提2.0半糖-twp", LocalCustomFontCatalog.displayNameForPath(otf.absolutePath))
        } finally {
            dirA.deleteRecursively()
            dirB.deleteRecursively()
        }
    }
}
