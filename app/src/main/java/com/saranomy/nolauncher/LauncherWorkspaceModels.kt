// molauncher contributors: added models & classification rules for Workstation (Theme 4) and Bookshelf Wallpaper (Theme 5), 2026-12-25. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.app.usage.UsageStatsManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.Locale

data class MemoItem(
    val id: String,
    val text: String,
    val done: Boolean = false,
    val createdAt: Long = 0L
)

data class RecentBookUi(
    val title: String,
    val packageName: String,
    val coverBitmap: Bitmap?
)

object WorkstationStore {
    private const val PREFS_NAME = "workstation_theme4"
    private const val KEY_MEMOS = "memos_v1"

    fun loadMemos(context: Context): List<MemoItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MEMOS, null) ?: return emptyList()
        return parseMemosJson(raw)
    }

    fun saveMemos(context: Context, memos: List<MemoItem>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MEMOS, encodeMemosJson(memos))
            .apply()
    }

    fun parseMemosJson(raw: String): List<MemoItem> = runCatching {
        val arr = MiniJson.parseArray(raw)
        arr.items.mapNotNull { entry ->
            val o = entry as? JsonObj ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val text = o.str("text")?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null
            MemoItem(
                id = id,
                text = text,
                done = (o.num("done")?.toInt() ?: 0) == 1,
                createdAt = o.num("createdAt")?.toLong() ?: 0L
            )
        }
    }.getOrDefault(emptyList())

    private fun jsonEscape(s: String): String = buildString(s.length + 8) {
        append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append(String.format(Locale.ROOT, "\\u%04x", ch.code)) else append(ch)
            }
        }
        append('"')
    }

    fun encodeMemosJson(memos: List<MemoItem>): String =
        memos.joinToString(prefix = "[", postfix = "]", separator = ",") { m ->
            "{\"id\":${jsonEscape(m.id)},\"text\":${jsonEscape(m.text)},\"done\":${if (m.done) 1 else 0},\"createdAt\":${m.createdAt}}"
        }

    fun loadRecentBooks(context: Context, installedPackages: Set<String>): List<RecentBookUi> {
        val result = mutableListOf<RecentBookUi>()
        val dir = context.filesDir

        // 1. momoBOOK Reader recent cover (from synced momo.db / cover_momo.jpg)
        val momoPkg = "com.moan.momoeinkreader"
        if (momoPkg in installedPackages || File(dir, "cover_momo.jpg").isFile) {
            val coverFile = File(dir, "cover_momo.jpg")
            val bmp = decodeCoverThumb(coverFile)
            val title = readMomoLatestTitle(File(dir, "momo.db")).ifBlank { "momoBOOK" }
            if (bmp != null || momoPkg in installedPackages) {
                result += RecentBookUi(title = title, packageName = momoPkg, coverBitmap = bmp)
            }
        }

        // 2. HyRead recent cover (cover.jpg)
        val hyPkg = "com.hyread.reader.v3"
        if (hyPkg in installedPackages || File(dir, "cover.jpg").isFile) {
            val hyFile = File(dir, "cover.jpg")
            val bmp = decodeCoverThumb(hyFile)
            if (bmp != null || hyPkg in installedPackages) {
                result += RecentBookUi(title = "HyRead", packageName = hyPkg, coverBitmap = bmp)
            }
        }

        // 3. Other installed reading apps as graceful cover/quick slots up to 3
        val fallbacks = listOf(
            "org.koreader.launcher" to "KOReader",
            "com.bilingify.readest" to "Readest",
            "com.readmoo.mooreader.v2" to "Readmoo",
            "com.kobobooks.android" to "Kobo",
            "tw.ebookservice.voler" to "台灣雲端書庫"
        )
        for ((pkg, label) in fallbacks) {
            if (result.size >= 3) break
            if (pkg in installedPackages && result.none { it.packageName == pkg }) {
                result += RecentBookUi(title = label, packageName = pkg, coverBitmap = null)
            }
        }
        return result.take(3)
    }

    private fun readMomoLatestTitle(dbFile: File): String {
        if (!dbFile.isFile) return ""
        return runCatching {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT title, name FROM Book WHERE lastReadTime > 0 ORDER BY lastReadTime DESC LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) {
                        val t = if (c.getType(0) == android.database.Cursor.FIELD_TYPE_STRING) c.getString(0) else ""
                        val n = if (c.getType(1) == android.database.Cursor.FIELD_TYPE_STRING) c.getString(1) else ""
                        t.ifBlank { n }
                    } else ""
                }
            }
        }.getOrDefault("")
    }

    private fun decodeCoverThumb(file: File): Bitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > 260 || bounds.outHeight / sample > 360) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }
}

object BookshelfRules {
    val READING_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.books",
        "tw.com.books.android.ebook",
        "com.hyread.reader.v3",
        "tw.ebookservice.voler",
        "tw.edu.nlpi.reader",
        "com.readmoo.mooreader.v2",
        "com.moan.momoeinkreader",
        "com.kobobooks.android",
        "com.kobo.android",
        "jp.bookwalker.kviewer.android",
        "jp.bookwalker.android",
        "org.koreader.launcher",
        "org.koreader.launcher.fdroid",
        "com.bilingify.readest",
        "com.amazon.kindle",
        "com.onyx.galaxy.global.booxreader",
        "com.flyersoft.moonreader",
        "com.flyersoft.moonreaderp",
        "com.anxcye.anx_reader",
        "com.nuazure.bookbuffet",
        "com.dragon.read",
        "com.kmxs.reader",
        "ntx.reader3",
        "com.pubu.reader"
    )

    val TOOL_PRIORITY_PACKAGES: List<String> = listOf(
        "com.aurora.store",
        "com.android.vending",
        "com.topjohnwu.magisk",
        "info.plateaukao.einkbro",
        "com.cxinventor.file.explorer",
        "com.android.documentsui",
        "org.localsend.localsend_app",
        "com.android.settings"
    )

    fun isReadingApp(packageName: String, label: String): Boolean {
        if (packageName in READING_PACKAGES) return true
        val p = packageName.lowercase(Locale.ROOT)
        val l = label.lowercase(Locale.ROOT)
        return "book" in p || "reader" in p || "ebook" in p || "library" in p ||
            "書" in l || "閱讀" in l || "讀" in l || "kobo" in l || "kindle" in l
    }

    data class ClassifiedApps<T>(
        val reading: List<T>,
        val tools: List<T>,
        val recent: List<T>
    )

    fun <T> classify(
        allApps: List<T>,
        recentPackages: List<String>,
        pkgOf: (T) -> String,
        labelOf: (T) -> String,
        maxReading: Int = 6,
        maxTools: Int = 3,
        maxRecent: Int = 4
    ): ClassifiedApps<T> {
        val byPkg = allApps.associateBy(pkgOf)
        val reading = allApps.filter { isReadingApp(pkgOf(it), labelOf(it)) }.take(maxReading)
        val readingSet = reading.mapTo(HashSet(), pkgOf)

        val prioritizedTools = TOOL_PRIORITY_PACKAGES.mapNotNull { byPkg[it] }.filter { pkgOf(it) !in readingSet }
        val remainingTools = allApps.filter { app ->
            val pkg = pkgOf(app)
            pkg !in readingSet && pkg !in TOOL_PRIORITY_PACKAGES
        }
        val tools = (prioritizedTools + remainingTools).take(maxTools)

        val recent = recentPackages.mapNotNull { byPkg[it] }.distinctBy(pkgOf).take(maxRecent)
        val finalRecent = if (recent.isNotEmpty()) recent else allApps.take(maxRecent)
        return ClassifiedApps(reading = reading, tools = tools, recent = finalRecent)
    }
}

class BookshelfPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("bookshelf_theme5", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_WALLPAPER_ENABLED = "wallpaper_enabled"
        private const val KEY_RECENT_LAUNCHED = "recent_launched"
    }

    var wallpaperEnabled: Boolean
        get() = prefs.getBoolean(KEY_WALLPAPER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_WALLPAPER_ENABLED, value).apply()

    fun recordLaunch(packageName: String) {
        val next = (listOf(packageName) + recentLaunched()).distinct().take(12)
        prefs.edit().putString(KEY_RECENT_LAUNCHED, next.joinToString(",")).apply()
    }

    fun recentLaunched(): List<String> =
        prefs.getString(KEY_RECENT_LAUNCHED, null)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

    fun queryRecentPackages(context: Context, launcherPackage: String): List<String> {
        val local = recentLaunched()
        if (!LocalReadingStats.hasUsageAccess(context)) return local
        val fromSystem = runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@runCatching emptyList()
            val end = System.currentTimeMillis()
            val start = end - 7L * 24L * 60L * 60_000L
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
                ?.filter { it.lastTimeUsed > 0L && it.packageName != launcherPackage }
                ?.sortedByDescending { it.lastTimeUsed }
                ?.map { it.packageName }
                ?.distinct()
                ?.take(8)
                ?: emptyList()
        }.getOrDefault(emptyList())
        return (local + fromSystem).distinct()
    }
}
