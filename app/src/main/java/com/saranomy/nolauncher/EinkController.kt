// molauncher contributors: added Moaan E-Ink controller & backup store (adapted from momobook-tune), 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.provider.Settings

data class EinkAppRow(
    val pkg: String,
    val dpi: Int = -1,
    val dpiOn: Int = 0,
    val refresh: Int = -1,
    val freq: Int = -1,
    val refreshOn: Int = 0
) {
    fun encode(): String = "$dpi $dpiOn $refresh $freq $refreshOn"

    fun describe(panelType: PanelType?): String {
        val parts = mutableListOf<String>()
        if (refreshOn == 1) {
            when (refresh) {
                2 -> parts += "快速"
                12 -> parts += if (panelType == PanelType.COLOR) "快速" else "A2"
                9 -> parts += if (panelType == PanelType.COLOR) "清楚" else "GLR16"
                in 0..Int.MAX_VALUE -> parts += "清楚"
            }
        }
        if (refreshOn == 1 && freq > 0) parts += "每 $freq 頁全刷"
        if (dpiOn == 1 && dpi > 0) parts += "DPI $dpi"
        return parts.joinToString(" · ")
    }

    companion object {
        fun decode(pkg: String, encoded: String): EinkAppRow? {
            val parts = encoded.trim().split(" ")
            if (parts.size != 5) return null
            val nums = parts.map { it.toIntOrNull() ?: return null }
            return EinkAppRow(
                pkg = pkg,
                dpi = nums[0],
                dpiOn = nums[1],
                refresh = nums[2],
                freq = nums[3],
                refreshOn = nums[4]
            )
        }
    }
}

data class ColorTuningPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val saturation: Int,
    val luminance: Int,
    val depth: Int
) {
    companion object {
        val FACTORY = ColorTuningPreset(
            id = "factory",
            label = "原廠預設 (80/60/70)",
            subtitle = "系統出廠平衡參數",
            saturation = 80,
            luminance = 60,
            depth = 70
        )
        val NO_BACKLIGHT_BALANCED = ColorTuningPreset(
            id = "no_backlight",
            label = "無背光平衡 (85/64/68)",
            subtitle = "關前光最舒服：補償灰底、淡色不洗白、深色陰影不糊",
            saturation = 85,
            luminance = 64,
            depth = 68
        )
        val VIVID_COMIC = ColorTuningPreset(
            id = "vivid",
            label = "漫畫增豔 (90/62/75)",
            subtitle = "繪本／漫畫色彩更飽和跳出",
            saturation = 90,
            luminance = 62,
            depth = 75
        )
        val ALL: List<ColorTuningPreset> = listOf(FACTORY, NO_BACKLIGHT_BALANCED, VIVID_COMIC)

        fun stepValue(current: Int, delta: Int): Int = (current + delta).coerceIn(0, 100)
    }
}

data class ColorSettingsState(
    val saturation: Int,
    val luminance: Int,
    val depth: Int
) {
    fun matches(preset: ColorTuningPreset): Boolean =
        saturation == preset.saturation && luminance == preset.luminance && depth == preset.depth
}

/**
 * Remembers each app's original row in Moaan's SystemUI `einksettings` table before first edit,
 * so resetting restores factory presets (e.g. KOReader/WPS custom DPI) instead of wiping them.
 */
class EinkOriginalStore(context: Context) {
    private val prefs = context.getSharedPreferences("eink_original_rows", Context.MODE_PRIVATE)

    fun remember(row: EinkAppRow) {
        if (!prefs.contains(row.pkg)) {
            prefs.edit().putString(row.pkg, row.encode()).commit()
        }
    }

    fun isModified(pkg: String): Boolean = prefs.contains(pkg)

    fun original(pkg: String): EinkAppRow? =
        prefs.getString(pkg, null)?.let { EinkAppRow.decode(pkg, it) }

    fun allOriginalPackages(): Set<String> = prefs.all.keys.toSet()

    fun forget(pkg: String) {
        prefs.edit().remove(pkg).commit()
    }
}

object EinkController {
    val TABLE_URI: Uri by lazy { Uri.parse("content://com.android.systemui.eink/einksettings") }

    private val ALLOWED_COLOR_PROPS = setOf(
        "persist.sys.mogu.color_saturation",
        "persist.sys.mogu.color_luminance",
        "persist.sys.mogu.color_depth"
    )

    private fun getServiceBinder(name: String): IBinder? = runCatching {
        Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, name) as? IBinder
    }.getOrNull()

    fun isEinkServiceAvailable(): Boolean = getServiceBinder("eink") != null

    fun isEinkTableAvailable(context: Context): Boolean = runCatching {
        context.contentResolver.query(TABLE_URI, arrayOf("package_name"), null, null, null)?.use { true } ?: false
    }.getOrDefault(false)

    /**
     * Whitelist-only wrapper around Moaan's `eink` binder transaction 5 (setProperty).
     * Never writes `refresh_type` (4 freezes panel), `pmic_vcom` (panel voltage), or `rkcfa.decolor`.
     */
    fun setWhitelistedProperty(key: String, value: String): Boolean {
        val valid = when (key) {
            "sys.eink.one_full_mode_timeline" -> value.toLongOrNull() != null
            in ALLOWED_COLOR_PROPS -> value.toIntOrNull()?.let { it in 0..100 } == true
            else -> false
        }
        if (!valid) return false

        val binder = getServiceBinder("eink") ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("android.os.IEinkManager")
            data.writeString(key)
            data.writeString(value)
            binder.transact(5, data, reply, 0)
            reply.readException()
            true
        } catch (_: Throwable) {
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun fullRefresh(): Boolean {
        val tick = ((SystemClock.uptimeMillis() / 100L) % 1_000_000L).toString()
        return setWhitelistedProperty("sys.eink.one_full_mode_timeline", tick)
    }

    fun readColorSettings(): ColorSettingsState = ColorSettingsState(
        saturation = DevicePanelPrefs.sysProp("persist.sys.mogu.color_saturation").toIntOrNull() ?: 80,
        luminance = DevicePanelPrefs.sysProp("persist.sys.mogu.color_luminance").toIntOrNull() ?: 60,
        depth = DevicePanelPrefs.sysProp("persist.sys.mogu.color_depth").toIntOrNull() ?: 70
    )

    val COLOR_PRESETS: List<ColorTuningPreset> get() = ColorTuningPreset.ALL

    fun stepColorValue(current: Int, delta: Int): Int = ColorTuningPreset.stepValue(current, delta)

    fun applyColorPreset(preset: ColorTuningPreset, triggerFullRefresh: Boolean = true): Boolean {
        val a = setWhitelistedProperty("persist.sys.mogu.color_saturation", preset.saturation.toString())
        val b = setWhitelistedProperty("persist.sys.mogu.color_luminance", preset.luminance.toString())
        val c = setWhitelistedProperty("persist.sys.mogu.color_depth", preset.depth.toString())
        if (a && b && c && triggerFullRefresh) {
            fullRefresh()
        }
        return a && b && c
    }

    fun setColorParam(key: String, value: Int): Boolean {
        if (key !in ALLOWED_COLOR_PROPS) return false
        return setWhitelistedProperty(key, value.coerceIn(0, 100).toString())
    }

    fun resetColorDefaults(): Boolean = applyColorPreset(COLOR_PRESETS.first(), triggerFullRefresh = false)

    fun getGlobalMode(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, "moan_eink_mode", -1)
    }.getOrDefault(-1)

    /** 0 = 清楚 (GC16), 2 = 快速 (DU), null = 原廠預設. False means WRITE_SECURE_SETTINGS missing. */
    fun setGlobalMode(context: Context, mode: Int?): Boolean = try {
        val cr = context.contentResolver
        if (mode == null) Settings.Global.putString(cr, "moan_eink_mode", null)
        else Settings.Global.putInt(cr, "moan_eink_mode", mode)
        true
    } catch (_: SecurityException) {
        false
    } catch (_: Throwable) {
        false
    }

    fun isAutoLightEnabled(context: Context): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, "mogu_auto_light_status", 0) == 1
    }.getOrDefault(false)

    fun setAutoLight(context: Context, enabled: Boolean): Boolean = try {
        val cr = context.contentResolver
        if (enabled) {
            Settings.Global.putInt(cr, "mogu_auto_light_status", 1)
            Settings.Global.putInt(cr, "mogu_auto_warm_status", 1)
        } else {
            Settings.Global.putString(cr, "mogu_auto_light_status", null)
            Settings.Global.putString(cr, "mogu_auto_warm_status", null)
        }
        true
    } catch (_: SecurityException) {
        false
    } catch (_: Throwable) {
        false
    }

    fun readAppRow(context: Context, pkg: String): EinkAppRow? = runCatching {
        context.contentResolver.query(
            TABLE_URI,
            arrayOf("app_dpi", "is_dpi_setting", "refresh_mode", "refresh_frequency", "is_refresh_setting"),
            "package_name=?",
            arrayOf(pkg),
            null
        )?.use { cur ->
            if (!cur.moveToFirst()) return@use null
            EinkAppRow(
                pkg = pkg,
                dpi = cur.getInt(0),
                dpiOn = cur.getInt(1),
                refresh = cur.getInt(2),
                freq = cur.getInt(3),
                refreshOn = cur.getInt(4)
            )
        }
    }.getOrNull()

    fun writeAppRow(context: Context, row: EinkAppRow): Boolean = runCatching {
        val values = ContentValues().apply {
            put("app_dpi", row.dpi)
            put("is_dpi_setting", row.dpiOn)
            put("refresh_mode", row.refresh)
            put("refresh_frequency", row.freq)
            put("is_refresh_setting", row.refreshOn)
        }
        val updated = context.contentResolver.update(TABLE_URI, values, "package_name=?", arrayOf(row.pkg))
        applyAppDpi(row.pkg, if (row.dpiOn == 1) row.dpi else -1)
        updated > 0
    }.getOrDefault(false)

    /** Moaan PackageManager extension transaction 201 = setAppDpiToMap(pkg, dpi). */
    fun applyAppDpi(pkg: String, dpi: Int) {
        val binder = getServiceBinder("package") ?: return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken("android.content.pm.IPackageManager")
            data.writeString(pkg)
            data.writeInt(dpi)
            binder.transact(201, data, reply, 0)
        } catch (_: Throwable) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun restartBackgroundApp(context: Context, pkg: String) {
        runCatching {
            context.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pkg)
        }
    }

    fun resetAll(context: Context, store: EinkOriginalStore, isColor: Boolean): Int {
        setGlobalMode(context, null)
        setAutoLight(context, false)
        if (isColor) {
            resetColorDefaults()
        }
        var restored = 0
        for (pkg in store.allOriginalPackages()) {
            val orig = store.original(pkg) ?: continue
            if (writeAppRow(context, orig)) {
                store.forget(pkg)
                restored++
            }
        }
        return restored
    }
}
