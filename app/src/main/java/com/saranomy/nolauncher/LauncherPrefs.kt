// molauncher contributors: added or modified for the reading dashboard, 2026-12-03. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.Context
import android.content.SharedPreferences

class LauncherPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("nolauncher_wave_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_INITIALIZED = "initialized_v1"
        private const val KEY_COLUMNS = "columns"
        private const val KEY_ROWS = "rows_per_page"
        private const val KEY_SHOW_BORDERS = "show_borders"
        private const val KEY_GRAYSCALE = "grayscale_icons"
        private const val KEY_SORT_BY_NAME = "sort_by_name"
        private const val KEY_HIDDEN = "hidden_packages"
        private const val KEY_ORDER = "custom_order"

        val DEFAULT_PRIORITY_ORDER = listOf(
            "tw.com.books.android.ebook",
            "com.kobobooks.android",
            "com.hyread.reader.v3",
            "com.nuazure.bookbuffet",
            "com.readmoo.mooreader.v2",
            "com.flyersoft.moonreaderp",
            "com.flyersoft.moonreader",
            "com.bilingify.readest",
            "com.anxcye.anx_reader",
            "ntx.reader3",
            "ntx.note2",
            "info.plateaukao.einkbro",
            "com.ntx.files",
            "com.android.documentsui",
            "com.synology.DSfile",
            "com.android.vending",
            "com.android.settings"
        )

        val DEFAULT_HIDDEN_PACKAGES = setOf(
            "local.momobook.dashboard",
            "com.saranomy.nolauncher.wave",
            "com.saranomy.nolauncher",
            "ntx.home",
            "app.lawnchair",
            "app.lawnchair.lawnicons.play",
            "org.chromium.webview_shell",
            "com.netronix.fw_upgrade_ota",
            "ntx.PowerEnhance",
            "io.github.sds100.keymapper.inputmethod.latin"
        )
    }

    init {
        if (!prefs.getBoolean(KEY_INITIALIZED, false)) {
            resetDefaults()
        }
    }

    var columns: Int
        get() = prefs.getInt(KEY_COLUMNS, 3).coerceIn(2, 5)
        set(value) = prefs.edit().putInt(KEY_COLUMNS, value.coerceIn(2, 5)).apply()

    var rowsPerPage: Int
        get() = prefs.getInt(KEY_ROWS, 4).coerceIn(3, 6)
        set(value) = prefs.edit().putInt(KEY_ROWS, value.coerceIn(3, 6)).apply()

    var showBorders: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BORDERS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_BORDERS, value).apply()

    fun hasGrayscaleSetting(): Boolean = prefs.contains(KEY_GRAYSCALE)

    var grayscaleIcons: Boolean
        get() = prefs.getBoolean(KEY_GRAYSCALE, false)
        set(value) = prefs.edit().putBoolean(KEY_GRAYSCALE, value).apply()

    var sortByName: Boolean
        get() = prefs.getBoolean(KEY_SORT_BY_NAME, false)
        set(value) = prefs.edit().putBoolean(KEY_SORT_BY_NAME, value).apply()

    var hiddenPackages: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN, DEFAULT_HIDDEN_PACKAGES)?.toSet()
            ?: DEFAULT_HIDDEN_PACKAGES
        set(value) = prefs.edit().putStringSet(KEY_HIDDEN, value.toSet()).apply()

    var customOrder: List<String>
        get() {
            val raw = prefs.getString(KEY_ORDER, null) ?: return DEFAULT_PRIORITY_ORDER
            return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
        set(value) {
            prefs.edit().putString(KEY_ORDER, value.distinct().joinToString(",")).apply()
        }

    fun setHidden(packageName: String, hidden: Boolean) {
        val updated = hiddenPackages.toMutableSet()
        if (hidden) updated.add(packageName) else updated.remove(packageName)
        hiddenPackages = updated
    }

    fun moveToTop(packageName: String, currentVisibleOrder: List<String>) {
        val list = currentVisibleOrder.toMutableList()
        list.remove(packageName)
        list.add(0, packageName)
        customOrder = list
        sortByName = false
    }

    fun moveBy(packageName: String, delta: Int, currentVisibleOrder: List<String>) {
        val list = currentVisibleOrder.toMutableList()
        val idx = list.indexOf(packageName)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (target == idx) return
        list.removeAt(idx)
        list.add(target, packageName)
        customOrder = list
        sortByName = false
    }

    fun resetDefaults() {
        prefs.edit()
            .putBoolean(KEY_INITIALIZED, true)
            .putInt(KEY_COLUMNS, 3)
            .putInt(KEY_ROWS, 4)
            .putBoolean(KEY_SHOW_BORDERS, true)
            .putBoolean(KEY_GRAYSCALE, false)
            .putBoolean(KEY_SORT_BY_NAME, false)
            .putStringSet(KEY_HIDDEN, DEFAULT_HIDDEN_PACKAGES)
            .putString(KEY_ORDER, DEFAULT_PRIORITY_ORDER.joinToString(","))
            .apply()
    }
}
