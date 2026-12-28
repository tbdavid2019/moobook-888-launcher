// molauncher contributors: added for 888theme multi-theme launcher support, 2026-12-17. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class HomeThemeSpec(
    val id: String,
    val order: Int,
    val title: String,
    val subtitle: String,
    val defaultFullscreen: Boolean
)

/**
 * 888theme registry: central extensible catalog of selectable home themes (主題 1 .. 主題 n).
 */
object HomeThemeRegistry {
    const val ID_CLASSIC = "classic"
    const val ID_DAILY_PROPHET = "daily_prophet"
    const val ID_ROC_CALENDAR = "roc_calendar"
    const val ID_WORKSTATION = "workstation"
    const val ID_BOOKSHELF = "bookshelf"
    const val ID_AUTHOR_SHELF = "author_shelf"

    val themes: List<HomeThemeSpec> = listOf(
        HomeThemeSpec(
            id = ID_CLASSIC,
            order = 1,
            title = "主題 1 · 經典閱讀儀表板",
            subtitle = "日期氣象・閱讀小工具・9 格常用應用",
            defaultFullscreen = false
        ),
        HomeThemeSpec(
            id = ID_DAILY_PROPHET,
            order = 2,
            title = "主題 2 · 預言家日報",
            subtitle = "全螢幕魔法報刊・大時鐘語錄・3×3 魔法程式目錄",
            defaultFullscreen = true
        ),
        HomeThemeSpec(
            id = ID_ROC_CALENDAR,
            order = 3,
            title = "主題 3 · 中華民國辦公日曆",
            subtitle = "政府國定假日／補班月曆・氣象・快速啟動列",
            defaultFullscreen = false
        ),
        HomeThemeSpec(
            id = ID_WORKSTATION,
            order = 4,
            title = "主題 4 · 雙欄閱讀工作台",
            subtitle = "雙欄行事曆・便利貼 Memo・繼續閱讀・音樂・快捷・4×3 應用",
            defaultFullscreen = false
        ),
        HomeThemeSpec(
            id = ID_BOOKSHELF,
            order = 5,
            title = "主題 5 · 分類書櫃桌布",
            subtitle = "大時鐘・5 顆快捷膠囊・淡雅背景桌布・閱讀書庫與最近使用",
            defaultFullscreen = false
        ),
        HomeThemeSpec(
            id = ID_AUTHOR_SHELF,
            order = 6,
            title = "主題 6 · 極簡作者書架",
            subtitle = "大字體本地書庫・依作者分組・注音快篩・一鍵繼續閱讀與晨報",
            defaultFullscreen = false
        )
    )

    fun resolve(id: String?): HomeThemeSpec =
        themes.firstOrNull { it.id == id } ?: themes.first()
}

enum class AppFontChoice(val id: String, val label: String, val subtitle: String) {
    SYSTEM("system", "系統黑體＋JetBrains Mono（預設）", "英文數字採 JetBrains Mono，中文採系統清晰黑體"),
    HUNINN("huninn", "粉圓圓體＋JetBrains Mono", "英文數字採 JetBrains Mono，中文採 jf open 粉圓 2.1（OFL）"),
    IANSUI("iansui", "芫荽手寫風＋JetBrains Mono", "英文數字採 JetBrains Mono，中文採芫荽體（類翩翩風，OFL）"),
    CUSTOM("custom", "自訂字型＋JetBrains Mono", "英文數字採 JetBrains Mono，中文套用 /sdcard/Fonts/ 自訂字型");

    companion object {
        fun resolve(id: String?): AppFontChoice =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

data class CustomFontEntry(
    val path: String,
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long
)

/**
 * Discovers and validates user-supplied `.ttf` / `.otf` fonts from standard device font folders
 * without bundling non-OFL fonts inside the APK.
 */
object LocalCustomFontCatalog {
    val DEFAULT_DIRS = listOf(
        "/storage/emulated/0/Fonts",
        "/storage/emulated/0/fonts",
        "/storage/emulated/0/koreader/fonts"
    )
    private val SUPPORTED_EXT = setOf("ttf", "otf")

    fun resolveReadableFontFile(path: String?): File? {
        val clean = path?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val file = File(clean)
        val ext = file.extension.lowercase(Locale.ROOT)
        if (!file.isFile || !file.canRead() || file.length() <= 0L || ext !in SUPPORTED_EXT) {
            return null
        }
        return file
    }

    fun displayNameForPath(path: String?): String {
        val name = path?.trim()?.takeIf { it.isNotEmpty() }?.let { File(it).nameWithoutExtension }.orEmpty()
        return name.ifBlank { "未選擇" }
    }

    fun listCustomFonts(dirs: List<String> = DEFAULT_DIRS): List<CustomFontEntry> {
        val seenKeys = HashSet<String>()
        val result = ArrayList<CustomFontEntry>()
        for (dirPath in dirs) {
            val dir = File(dirPath)
            if (!dir.isDirectory || !dir.canRead()) continue
            val files = dir.listFiles() ?: continue
            for (file in files) {
                val ext = file.extension.lowercase(Locale.ROOT)
                if (!file.isFile || !file.canRead() || file.length() <= 0L || ext !in SUPPORTED_EXT) continue
                val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath).lowercase(Locale.ROOT)
                if (seenKeys.add(key)) {
                    result += CustomFontEntry(
                        path = file.absolutePath,
                        fileName = file.name,
                        displayName = file.nameWithoutExtension.ifBlank { file.name },
                        sizeBytes = file.length()
                    )
                }
            }
        }
        return result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    }
}

enum class ProphetIconKey(val label: String) {
    BOOK("書本"),
    NOVEL("卷軸書冊"),
    OWL("貓頭鷹"),
    WAND("魔杖"),
    COMPASS("羅盤"),
    CRYSTAL("水晶球"),
    FLASK("藥水燒瓶"),
    GEAR_SUN("齒輪太陽"),
    CASTLE("城堡"),
    QUILL("羽毛筆"),
    LANTERN("提燈"),
    FOLDER("檔案櫃"),
    GLASSES("圓框眼鏡"),
    LIGHTNING("閃電"),
    BOOKMARK("書籤"),
    MAIL("貓頭鷹郵件")
}

object ProphetActions {
    const val ALL_APPS = "action:all_apps"
    const val THEME_SETTINGS = "action:theme_settings"
    const val DATE_SETTINGS = "action:date_settings"

    data class ShortcutMeta(val token: String, val label: String, val subtitle: String, val icon: ProphetIconKey)

    val ALL = listOf(
        ShortcutMeta(ALL_APPS, "全部 App", "魔法總覽", ProphetIconKey.CASTLE),
        ShortcutMeta(THEME_SETTINGS, "888theme", "主題切換", ProphetIconKey.WAND),
        ShortcutMeta(DATE_SETTINGS, "時間設定", "時區校準", ProphetIconKey.COMPASS)
    )

    fun find(token: String): ShortcutMeta? = ALL.firstOrNull { it.token == token }
}

object DailyProphetRules {
    val QUOTES = listOf(
        "「閱讀是最溫柔的魔法，願今日墨香常伴。」",
        "「每一頁翻動，都是通往未知世界的港口鑰。」",
        "「字句如星辰，在靜謐的紙頁上悄悄發光。」",
        "「真正的魔法，藏在耐心讀完的每一本書裡。」",
        "「墨水未乾之前，故事永遠有新的可能。」",
        "「在喧囂之外，替自己留一盞閱讀的燈。」",
        "「書頁會舊，但讀進心裡的風景永遠鮮活。」",
        "「今日宜靜心翻書，忌被瑣事打擾。」",
        "「好書像老友，隨時翻開都能重逢。」",
        "「願你的思考比魔杖更敏銳，比夜空更開闊。」",
        "「慢下來讀一段文字，時間也會溫柔相待。」",
        "「圖書館的大門，永遠為好奇的心敞開。」"
    )

    private val PRIORITY_PACKAGES = listOf(
        "com.moan.momoeinkreader",
        "tw.com.books.android.ebook",
        "org.koreader.launcher",
        "com.bilingify.readest",
        "com.hyread.reader.v3",
        "com.readmoo.mooreader.v2",
        "com.kobobooks.android",
        "com.dragon.read",
        "com.kmxs.reader",
        "com.android.vending",
        "com.aurora.store",
        "org.localsend.localsend_app",
        "info.plateaukao.einkbro",
        "com.topjohnwu.magisk",
        "com.android.settings"
    )

    fun seasonEdition(monthValue: Int): String = when (monthValue) {
        in 3..5 -> "SPRING EDITION"
        in 6..8 -> "SUMMER EDITION"
        in 9..11 -> "AUTUMN EDITION"
        else -> "WINTER EDITION"
    }

    fun englishMonthDay(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)).uppercase(Locale.ENGLISH)

    fun quoteFor(dayOfYear: Int, offset: Int): String {
        val size = QUOTES.size.toLong()
        val idx = ((dayOfYear.toLong() + offset.toLong()).mod(size)).toInt()
        return QUOTES[idx]
    }

    fun initialSlots(installedPackages: Set<String>, classicFavorites: List<String>): List<String> {
        val picked = LinkedHashSet<String>()
        classicFavorites.filter { it in installedPackages }.forEach {
            if (picked.size < 9) picked.add(it)
        }
        PRIORITY_PACKAGES.filter { it in installedPackages }.forEach {
            if (picked.size < 9) picked.add(it)
        }
        installedPackages.sorted().forEach {
            if (picked.size < 9) picked.add(it)
        }
        if (picked.size < 9) {
            picked.add(ProphetActions.ALL_APPS)
        }
        return picked.take(9)
    }

    fun defaultSubtitle(token: String, label: String): String {
        ProphetActions.find(token)?.let { return it.subtitle }
        val pkg = token.lowercase(Locale.ROOT)
        val name = label.lowercase(Locale.ROOT)
        return when {
            "momo" in pkg || "momo" in name -> "momo 書城"
            "koreader" in pkg || "koreader" in name -> "深度閱讀"
            "readest" in pkg || "readest" in name -> "跨端書庫"
            "hyread" in pkg || "hyread" in name -> "圖書館借閱"
            "readmoo" in pkg || "讀墨" in name -> "讀墨書房"
            "kobo" in pkg || "kobo" in name -> "樂天書城"
            "kindle" in pkg || "kindle" in name -> "全球書庫"
            "dragon.read" in pkg || "番茄" in name -> "小說閱讀"
            "kmxs" in pkg || "七貓" in name -> "藏書閣"
            "vending" in pkg || "aurora" in pkg || "play 商店" in name || "play store" in name -> "魔法商店"
            "localsend" in pkg || "localsend" in name -> "飛路傳書"
            "einkbro" in pkg || "browser" in pkg || "chrome" in pkg -> "墨水瀏覽"
            "magisk" in pkg || "magisk" in name -> "核心管理"
            pkg == "com.android.settings" || name == "設定" || name == "settings" -> "系統設定"
            "float" in pkg || "懸浮" in name -> "懸浮水晶"
            "file" in pkg || "documentsui" in pkg || "檔案" in name -> "卷宗檔案"
            "note" in pkg || "筆記" in name -> "魔法筆記"
            "dict" in pkg || "translat" in pkg || "字典" in name -> "咒語翻譯"
            else -> "魔法程式"
        }
    }

    fun defaultIconKey(token: String, label: String): ProphetIconKey {
        ProphetActions.find(token)?.let { return it.icon }
        val pkg = token.lowercase(Locale.ROOT)
        val name = label.lowercase(Locale.ROOT)
        return when {
            "kmxs" in pkg || "七貓" in name -> ProphetIconKey.OWL
            "dragon.read" in pkg || "番茄" in name -> ProphetIconKey.NOVEL
            "readest" in pkg || "readest" in name -> ProphetIconKey.BOOKMARK
            "koreader" in pkg || "koreader" in name -> ProphetIconKey.FLASK
            "momo" in pkg || "hyread" in pkg || "kobo" in pkg || "readmoo" in pkg || "kindle" in pkg || "reader" in pkg || "book" in pkg -> ProphetIconKey.BOOK
            "vending" in pkg || "aurora" in pkg || "play 商店" in name || "play store" in name -> ProphetIconKey.WAND
            "localsend" in pkg || "einkbro" in pkg || "browser" in pkg || "chrome" in pkg -> ProphetIconKey.COMPASS
            "float" in pkg || "懸浮" in name -> ProphetIconKey.CRYSTAL
            pkg == "com.android.settings" || name == "設定" || name == "settings" -> ProphetIconKey.GEAR_SUN
            "magisk" in pkg || "magisk" in name -> ProphetIconKey.CASTLE
            "note" in pkg || "筆記" in name -> ProphetIconKey.QUILL
            "file" in pkg || "documentsui" in pkg || "檔案" in name -> ProphetIconKey.FOLDER
            "dict" in pkg || "translat" in pkg || "search" in pkg -> ProphetIconKey.GLASSES
            "mail" in pkg || "gmail" in pkg -> ProphetIconKey.MAIL
            "light" in pkg || "亮度" in name -> ProphetIconKey.LANTERN
            else -> ProphetIconKey.BOOK
        }
    }
}

class HomeThemePrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("home_888theme", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_ACTIVE_THEME = "active_theme_id"
        private const val KEY_FONT_CHOICE = "app_font_choice"
        private const val KEY_CUSTOM_FONT_PATH = "custom_font_path"
        private const val KEY_FULLSCREEN_PREFIX = "fullscreen_"
        private const val KEY_PROPHET_SLOTS = "prophet_slots"
        private const val KEY_PROPHET_LINE_ART = "prophet_line_art"
        private const val KEY_PROPHET_QUOTE_OFFSET = "prophet_quote_offset"
        private const val KEY_CUSTOM_TITLE_PREFIX = "prophet_title_"
        private const val KEY_CUSTOM_SUBTITLE_PREFIX = "prophet_sub_"
        private const val KEY_CUSTOM_ICON_PREFIX = "prophet_icon_"
    }

    var activeThemeId: String
        get() = HomeThemeRegistry.resolve(prefs.getString(KEY_ACTIVE_THEME, HomeThemeRegistry.ID_CLASSIC)).id
        set(value) = prefs.edit().putString(KEY_ACTIVE_THEME, HomeThemeRegistry.resolve(value).id).apply()

    var fontChoice: AppFontChoice
        get() = AppFontChoice.resolve(prefs.getString(KEY_FONT_CHOICE, AppFontChoice.SYSTEM.id))
        set(value) = prefs.edit().putString(KEY_FONT_CHOICE, value.id).apply()

    var customFontPath: String?
        get() = prefs.getString(KEY_CUSTOM_FONT_PATH, null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) = prefs.edit().apply {
            val clean = value?.trim().orEmpty()
            if (clean.isEmpty()) remove(KEY_CUSTOM_FONT_PATH) else putString(KEY_CUSTOM_FONT_PATH, clean)
        }.apply()

    fun isFullscreen(theme: HomeThemeSpec): Boolean {
        val key = KEY_FULLSCREEN_PREFIX + theme.id
        return if (prefs.contains(key)) prefs.getBoolean(key, theme.defaultFullscreen)
        else theme.defaultFullscreen
    }

    fun setFullscreen(themeId: String, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FULLSCREEN_PREFIX + themeId, enabled).apply()
    }

    var prophetUseLineArt: Boolean
        get() = prefs.getBoolean(KEY_PROPHET_LINE_ART, true)
        set(value) = prefs.edit().putBoolean(KEY_PROPHET_LINE_ART, value).apply()

    var prophetQuoteOffset: Int
        get() = prefs.getInt(KEY_PROPHET_QUOTE_OFFSET, 0).mod(DailyProphetRules.QUOTES.size)
        set(value) = prefs.edit().putInt(KEY_PROPHET_QUOTE_OFFSET, value.mod(DailyProphetRules.QUOTES.size)).apply()

    fun hasProphetSlots(): Boolean = prefs.contains(KEY_PROPHET_SLOTS)

    fun loadProphetSlots(): List<String> =
        prefs.getString(KEY_PROPHET_SLOTS, null)
            ?.split("|")
            ?.filter { it.isNotBlank() }
            ?.take(9)
            ?: emptyList()

    fun saveProphetSlots(slots: List<String>) {
        prefs.edit().putString(KEY_PROPHET_SLOTS, slots.distinct().take(9).joinToString("|")).apply()
    }

    fun customTitle(token: String): String? =
        prefs.getString(KEY_CUSTOM_TITLE_PREFIX + token, null)?.takeIf { it.isNotBlank() }

    fun customSubtitle(token: String): String? =
        prefs.getString(KEY_CUSTOM_SUBTITLE_PREFIX + token, null)

    fun customIconKey(token: String): ProphetIconKey? {
        val raw = prefs.getString(KEY_CUSTOM_ICON_PREFIX + token, null) ?: return null
        return ProphetIconKey.entries.firstOrNull { it.name == raw }
    }

    fun setSlotCustomization(token: String, title: String?, subtitle: String?, iconKey: ProphetIconKey?) {
        prefs.edit().apply {
            if (title.isNullOrBlank()) remove(KEY_CUSTOM_TITLE_PREFIX + token)
            else putString(KEY_CUSTOM_TITLE_PREFIX + token, title.trim())

            if (subtitle == null) remove(KEY_CUSTOM_SUBTITLE_PREFIX + token)
            else putString(KEY_CUSTOM_SUBTITLE_PREFIX + token, subtitle.trim())

            if (iconKey == null) remove(KEY_CUSTOM_ICON_PREFIX + token)
            else putString(KEY_CUSTOM_ICON_PREFIX + token, iconKey.name)
        }.apply()
    }
}
