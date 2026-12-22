// molauncher contributors: added root system tweaks for momoBOOK (boost, contrast, keys, gesture, HyRead fix, HA standby), 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.Context
import java.io.File
import java.io.FileOutputStream

object RootTweaks {
    private const val FAST_SCRIPT = "/data/adb/service.d/momotune-fast.sh"
    private const val FAST_ORIG_FILE = "/data/local/tmp/momotune-fast-orig.txt"
    private const val CPU_MIN = "/sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq"
    private const val GPU_MIN = "/sys/class/devfreq/fde60000.gpu/min_freq"
    private const val FTS_GESTURE_MODE = "/sys/devices/platform/fe5a0000.i2c/i2c-1/1-0038/fts_gesture_mode"
    private const val HA_DIR = "/data/adb/momobook-ha"

    private val BLOAT_PACKAGES = listOf(
        "com.android.printspooler",
        "com.android.traceur",
        "com.android.dynsystem",
        "com.android.managedprovisioning",
        "com.android.providers.calendar",
        "com.android.localtransport",
        "com.android.se"
    )

    @Volatile
    var lastError: String = ""
        private set

    fun suBinary(): String? = listOf("/debug_ramdisk/su", "/system/bin/su", "/system/xbin/su", "su")
        .firstOrNull { path -> path == "su" || File(path).exists() }

    fun su(cmd: String): Boolean {
        val bin = suBinary()
        if (bin == null) {
            lastError = "找不到 su 執行檔"
            return false
        }
        return try {
            val proc = ProcessBuilder(bin, "-c", cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            val code = proc.waitFor()
            if (code == 0) {
                lastError = ""
                true
            } else {
                lastError = out.ifBlank { "exit=$code" }
                false
            }
        } catch (t: Throwable) {
            lastError = t.message ?: "執行失敗"
            false
        }
    }

    /**
     * Syncs local UI toggle states with actual device files/props in a single root call,
     * so optimizations applied via ADB scripts (e.g. optimize_reading_apps.sh) show accurately.
     */
    fun probeDeviceState(context: Context): Boolean {
        val bin = suBinary() ?: return false
        val out = try {
            val cmd = "[ -f $FAST_SCRIPT ] && echo fast=1 || echo fast=0; " +
                "[ -f /data/local/tmp/webview-command-line ] && echo hyread_fix=1 || echo hyread_fix=0; " +
                "[ -f /data/adb/service.d/momo-keys.sh ] && echo keys=1 || echo keys=0; " +
                "[ -f /data/adb/service.d/momo-gesture.sh ] && echo gesture=1 || echo gesture=0; " +
                "(pm list packages -d --user 0 2>/dev/null | grep -q com.android.printspooler) && echo bloat=1 || echo bloat=0; " +
                "wp=\$(getprop persist.sys.mogu.wallpaper 2>/dev/null); " +
                "if [ -f $HA_DIR/dash ]; then echo dash=\$(cat $HA_DIR/dash 2>/dev/null); " +
                "elif printf '%s' \"\$wp\" | grep -q 'dash\\.png'; then echo dash=0; else echo dash=-1; fi; " +
                "[ -f $HA_DIR/dash_always ] && echo dash_always=1 || echo dash_always=0"
            val proc = ProcessBuilder(bin, "-c", cmd).redirectErrorStream(true).start()
            val text = proc.inputStream.bufferedReader().readText()
            if (proc.waitFor() != 0) return false
            text
        } catch (_: Throwable) {
            return false
        }
        val map = out.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }.toMap()
        val prefs = context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE)
        val dashAlarm = context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE)
        val probedDash = map["dash"]?.toIntOrNull()
        val curDash = prefs.getInt("dash", -1)
        val resolvedDash = when {
            probedDash == null -> curDash
            probedDash < 0 -> -1
            probedDash == 0 && curDash > 0 -> curDash
            else -> probedDash
        }
        prefs.edit()
            .putBoolean("fast", map["fast"] == "1")
            .putBoolean("hyread_fix", map["hyread_fix"] == "1")
            .putBoolean("keys", map["keys"] == "1")
            .putBoolean("gesture", map["gesture"] == "1")
            .putBoolean("bloat_disabled", map["bloat"] == "1")
            .putInt("dash", resolvedDash)
            .apply()
        if (resolvedDash >= 0) {
            dashAlarm.edit().putInt("minutes", resolvedDash).apply()
        }
        val haDashAlways = map["dash_always"] == "1"
        if (haDashAlways) {
            runCatching { File(context.filesDir, "dash_always").createNewFile() }
        }
        return true
    }

    fun isFastOn(context: Context): Boolean {
        val pref = context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getBoolean("fast", false)
        return pref || File(FAST_SCRIPT).exists()
    }

    fun setFast(context: Context, enabled: Boolean): Boolean {
        val prefs = context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE)
        val cmd = if (enabled) {
            val curCpu = runCatching { File(CPU_MIN).takeIf { it.canRead() }?.readText()?.trim() }.getOrNull()
                ?.toLongOrNull()?.toString() ?: "216000"
            val curGpu = runCatching { File(GPU_MIN).takeIf { it.canRead() }?.readText()?.trim() }.getOrNull()
                ?.toLongOrNull()?.toString() ?: "100000000"
            if (!prefs.contains("orig_cpu_min")) {
                prefs.edit().putString("orig_cpu_min", curCpu).putString("orig_gpu_min", curGpu).apply()
            }
            "[ -f $FAST_ORIG_FILE ] || printf '%s %s\\n' \"\$(cat $CPU_MIN 2>/dev/null || echo $curCpu)\" \"\$(cat $GPU_MIN 2>/dev/null || echo $curGpu)\" > $FAST_ORIG_FILE; " +
                "mkdir -p /data/adb/service.d && printf '%s\\n' '#!/system/bin/sh'" +
                " '# momoBOOK page-turn boost: CPU >= 1104 MHz, GPU >= 600 MHz (still at 825 mV)'" +
                " 'while [ \"\$(getprop sys.boot_completed)\" != 1 ]; do sleep 5; done'" +
                " 'sleep 15'" +
                " 'echo 1104000 > $CPU_MIN'" +
                " 'echo 600000000 > $GPU_MIN' > $FAST_SCRIPT" +
                " && chmod 755 $FAST_SCRIPT" +
                " && echo 1104000 > $CPU_MIN && echo 600000000 > $GPU_MIN"
        } else {
            val origCpu = prefs.getString("orig_cpu_min", "216000") ?: "216000"
            val origGpu = prefs.getString("orig_gpu_min", "100000000") ?: "100000000"
            "rm -f $FAST_SCRIPT; oc=$origCpu; og=$origGpu; " +
                "if [ -f $FAST_ORIG_FILE ]; then read -r oc og < $FAST_ORIG_FILE; rm -f $FAST_ORIG_FILE; fi; " +
                "echo \"\${oc:-$origCpu}\" > $CPU_MIN && echo \"\${og:-$origGpu}\" > $GPU_MIN"
        }
        val ok = su(cmd)
        if (ok) {
            prefs.edit().putBoolean("fast", enabled).apply()
        }
        return ok
    }

    fun getColorContrast(context: Context): Int {
        val prop = DevicePanelPrefs.sysProp("persist.vendor.rkcfa.contgain").toIntOrNull()
        return prop ?: context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getInt("contrast", 64)
    }

    /**
     * Color-only RKCFA contrast (`persist.vendor.rkcfa.contgain`, factory 64, blind-test best 80, range 32..128).
     * Never writes `persist.vendor.rkcfa.decolor`.
     */
    fun setColorContrast(context: Context, value: Int): Boolean {
        if (value !in 32..128) return false
        val prefs = context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE)
        if (!prefs.contains("orig_contrast_saved")) {
            val rawOrig = DevicePanelPrefs.sysProp("persist.vendor.rkcfa.contgain").trim()
            prefs.edit()
                .putBoolean("orig_contrast_saved", true)
                .putString("orig_contrast_raw", rawOrig)
                .apply()
        }
        val cmd = if (value == 64) {
            "resetprop -p --delete persist.vendor.rkcfa.contgain"
        } else {
            "setprop persist.vendor.rkcfa.contgain $value"
        }
        val ok = su(cmd)
        if (ok) {
            prefs.edit().putInt("contrast", value).apply()
        }
        return ok
    }

    fun resetColorContrast(context: Context): Boolean {
        val prefs = context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE)
        val origRaw = prefs.getString("orig_contrast_raw", "").orEmpty()
        val origInt = origRaw.toIntOrNull()
        val cmd = if (origInt == null || origInt == 64) {
            "resetprop -p --delete persist.vendor.rkcfa.contgain"
        } else {
            "setprop persist.vendor.rkcfa.contgain $origInt"
        }
        val ok = su(cmd)
        if (ok) {
            prefs.edit().putInt("contrast", origInt ?: 64).apply()
        }
        return ok
    }

    fun isBloatDisabled(context: Context): Boolean =
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getBoolean("bloat_disabled", false)

    fun setBloatDisabled(context: Context, disable: Boolean): Boolean {
        val verb = if (disable) "pm disable-user --user 0" else "pm enable"
        val cmd = BLOAT_PACKAGES.joinToString("; ") { "$verb $it 2>/dev/null || true" }
        val ok = su(cmd)
        if (ok) {
            context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putBoolean("bloat_disabled", disable).apply()
        }
        return ok
    }

    fun isHyreadDanglingFixOn(context: Context): Boolean =
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getBoolean("hyread_fix", false)

    fun setHyreadDanglingFix(context: Context, enabled: Boolean): Boolean {
        val cmd = if (enabled) {
            "printf '%s\\n' '_ --disable-features=PartitionAllocDanglingPtr' > /data/local/tmp/webview-command-line" +
                " && chmod 644 /data/local/tmp/webview-command-line" +
                " && am set-debug-app --persistent com.hyread.reader.v3"
        } else {
            "am clear-debug-app && rm -f /data/local/tmp/webview-command-line"
        }
        val ok = su(cmd)
        if (ok) {
            context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putBoolean("hyread_fix", enabled).apply()
        }
        return ok
    }

    fun isFeatureEnabled(context: Context, name: String): Boolean =
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getBoolean(name, false)

    fun setFeature(context: Context, name: String, enabled: Boolean): Boolean {
        val cacheDir = runCatching { copyTweaksAssets(context) }.getOrNull() ?: return false
        val sd = "/data/adb/service.d"
        val klDir = "/data/system/devices/keylayout"
        val rebind = "echo gpio-keys > /sys/bus/platform/drivers/gpio-keys/unbind 2>/dev/null; sleep 1; echo gpio-keys > /sys/bus/platform/drivers/gpio-keys/bind 2>/dev/null; "

        val cmd = when (name) {
            "keys" -> if (enabled) {
                "mkdir -p $klDir $sd && cp '$cacheDir/gpio-keys.kl' '$klDir/' && chown -R system:system /data/system/devices && chmod 644 '$klDir/gpio-keys.kl' && restorecon -R /data/system/devices && " +
                    "pkill -f 'service.d/momo-key[s]' 2>/dev/null || true; " +
                    "cp '$cacheDir/momo-keys.sh' '$sd/' && chmod 755 '$sd/momo-keys.sh' && $rebind" +
                    "(nohup sh '$sd/momo-keys.sh' </dev/null >/dev/null 2>&1 &)"
            } else {
                // Bracket prevents pkill -f from matching this su -c shell command itself.
                "n=momo-key; pkill -f 'service.d/momo-key[s]' 2>/dev/null; rm -f '$klDir/gpio-keys.kl' '$sd/'\${n}s.sh; $rebind true"
            }
            "gesture" -> if (enabled) {
                "mkdir -p $sd && pkill -f 'service.d/momo-gestur[e]' 2>/dev/null || true; " +
                    "cp '$cacheDir/momo-gesture.sh' '$sd/' && chmod 755 '$sd/momo-gesture.sh' && " +
                    "{ [ -f /data/adb/momo-gesture.conf ] || cp '$cacheDir/momo-gesture.conf' /data/adb/; } && " +
                    "(nohup sh '$sd/momo-gesture.sh' </dev/null >/dev/null 2>&1 &)"
            } else {
                "n=momo-gestur; pkill -f 'service.d/momo-gestur[e]' 2>/dev/null; rm -f '$sd/'\${n}e.sh; [ -w '$FTS_GESTURE_MODE' ] && echo 0 > '$FTS_GESTURE_MODE'; true"
            }
            else -> return false
        }

        val ok = su(cmd)
        if (ok) {
            context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putBoolean(name, enabled).apply()
        }
        return ok
    }

    fun getDashMode(context: Context): Int =
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getInt("dash", -1)

    fun isDashAlwaysOn(context: Context): Boolean =
        File(context.filesDir, "dash_always").exists() ||
            context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).getBoolean("dash_always", false)

    fun setDashAlways(context: Context, enabled: Boolean): Boolean {
        val localFlag = File(context.filesDir, "dash_always")
        runCatching {
            if (enabled) localFlag.createNewFile() else localFlag.delete()
        }
        val cmd = if (enabled) {
            "{ [ -d $HA_DIR ] && touch $HA_DIR/dash_always; } || true"
        } else {
            "rm -f $HA_DIR/dash_always 2>/dev/null || true"
        }
        su(cmd)
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putBoolean("dash_always", enabled).apply()
        val minutes = getDashMode(context)
        if (minutes > 0) {
            updateNextRefreshLabel(context, minutes)
            applyRenderedStandbyToSystem(context, DevicePanelPrefs(context).resolveActivePanel())
        }
        return true
    }

    fun updateNextRefreshLabel(context: Context, minutes: Int) {
        val haPrefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        val shouldShowNext = minutes > 0 && (DashAlarmReceiver.isPlugged(context) || isDashAlwaysOn(context))
        val nextText = if (shouldShowNext) {
            val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MINUTE, minutes) }
            String.format(java.util.Locale.ROOT, "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
        } else {
            ""
        }
        haPrefs.edit().putString("next", nextText).commit()
    }

    fun setDashMode(context: Context, minutes: Int, panelType: PanelType? = null): Boolean {
        val cmd = if (minutes < 0) {
            "rm -f $HA_DIR/dash 2>/dev/null || true; " +
                "resetprop -p --delete persist.sys.mogu.wallpaper 2>/dev/null || true; " +
                "setprop persist.sys.mogu.wallpaper data/mogu/1315464001.png"
        } else {
            "{ [ -d $HA_DIR ] && echo $minutes > $HA_DIR/dash; } || true"
        }
        val ok = su(cmd)
        if (!ok) return false
        if (minutes >= 0) {
            LocalReadingStats.syncToHaPrefs(context)
            updateNextRefreshLabel(context, minutes)
            val style = context.getSharedPreferences("hacard", Context.MODE_PRIVATE).getString("style", "").orEmpty()
            if (style == "cover") syncLatestBookCover(context)
            if (!applyRenderedStandbyToSystem(context, panelType)) return false
        } else {
            context.getSharedPreferences("hacard", Context.MODE_PRIVATE).edit().putString("next", "").commit()
        }
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putInt("dash", minutes).apply()
        context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE).edit().putInt("minutes", minutes.coerceAtLeast(0)).apply()
        DashAlarmReceiver.schedule(context, minutes.coerceAtLeast(0))
        return true
    }

    fun applyRenderedStandbyToSystem(context: Context, panelType: PanelType?): Boolean {
        val rendered = runCatching {
            ReadingStandbyRenderer.render(context, panelType)
        }.getOrNull() ?: return false
        return su(
            "mkdir -p /data/mogu && cp '${rendered.absolutePath}' /data/mogu/dash.tmp && mv /data/mogu/dash.tmp /data/mogu/dash.png && " +
                "chown system:system /data/mogu/dash.png && chmod 644 /data/mogu/dash.png && " +
                "restorecon /data/mogu/dash.png 2>/dev/null || true; " +
                "setprop persist.sys.mogu.wallpaper /data/mogu/dash.png"
        )
    }

    /**
     * Triggers a brief wake/sleep cycle so momoBOOK's hwcomposer (`hwc_set_power_mode`) reloads
     * `/data/mogu/dash.png` while in stand mode. Skips if `ha-report.sh` is running (it handles
     * wake/sleep itself on `alarm_tick`) or if the screen is currently awake.
     */
    fun wakeAndSleepForStandbyRefresh(): Boolean = su(
        "if pgrep -f 'ha-report\\.sh' >/dev/null 2>&1; then exit 0; fi; " +
            "if ! dumpsys power 2>/dev/null | grep -q 'mWakefulness=Awake'; then " +
            "input keyevent KEYCODE_WAKEUP; sleep 2; input keyevent KEYCODE_SLEEP; " +
            "fi"
    )

    fun syncHyreadCoverIfPresent(context: Context): Boolean = syncLatestBookCover(context)

    /**
     * Syncs both HyRead's latest cover (preserving HIBERNATE_PIC.xml mtime) and momoBOOK Reader's
     * Room DB (`mybook-room.db` + `-wal`) plus its cover image so cover mode works standalone
     * without requiring `ha-report.sh`.
     */
    fun syncLatestBookCover(context: Context): Boolean {
        val filesDir = context.filesDir.absolutePath
        su(
            "F='$filesDir'; own=\$(stat -c %u:%g \"\$F\"); " +
                "pf=/data/data/com.hyread.reader.v3/shared_prefs/HIBERNATE_PIC.xml; " +
                "f=\$(sed -n 's:.*<string name=\"LastReadCover\">\\(.*\\)</string>.*:\\1:p' \"\$pf\" 2>/dev/null); " +
                "if [ -n \"\$f\" ] && [ -s \"\$f\" ]; then " +
                "cp \"\$f\" \"\$F/cover.tmp\" && mv \"\$F/cover.tmp\" \"\$F/cover.jpg\" && chown \"\$own\" \"\$F/cover.jpg\" && chmod 600 \"\$F/cover.jpg\"; " +
                "fi; " +
                "[ -f \"\$F/cover.jpg\" ] && [ -f \"\$pf\" ] && touch -r \"\$pf\" \"\$F/cover.jpg\"; " +
                "db=/data/data/com.moan.momoeinkreader/databases/mybook-room.db; " +
                "if [ -f \"\$db\" ]; then " +
                "for x in '' -wal; do [ -f \"\$db\$x\" ] && cp \"\$db\$x\" \"\$F/momo.db\$x\" && chown \"\$own\" \"\$F/momo.db\$x\" && chmod 600 \"\$F/momo.db\$x\"; done; " +
                "fi; true"
        )
        // Inspect momo.db (populates momo_cover_path if momoBOOK Reader has a book)
        ReadingStandbyRenderer.pickCover(context)
        val momoPathFile = File(context.filesDir, "momo_cover_path")
        val momoPath = runCatching { momoPathFile.takeIf { it.isFile }?.readText()?.trim().orEmpty() }.getOrDefault("")
        if (momoPath.startsWith("/")) {
            su(
                "F='$filesDir'; own=\$(stat -c %u:%g \"\$F\"); " +
                    "if [ -s '$momoPath' ]; then cp '$momoPath' \"\$F/cover_momo.tmp\" && mv \"\$F/cover_momo.tmp\" \"\$F/cover_momo.jpg\" && chown \"\$own\" \"\$F/cover_momo.jpg\" && chmod 600 \"\$F/cover_momo.jpg\"; fi; true"
            )
        } else if (momoPath.startsWith("http://") || momoPath.startsWith("https://")) {
            val srcMarker = File(context.filesDir, "cover_momo.src")
            val targetCover = File(context.filesDir, "cover_momo.jpg")
            val cachedUrl = runCatching { srcMarker.takeIf { it.isFile }?.readText()?.trim().orEmpty() }.getOrDefault("")
            if (cachedUrl != momoPath || targetCover.length() == 0L) {
                runCatching {
                    val bytes = kotlinx.coroutines.runBlocking {
                        NetworkUtil.httpGetBytesBounded(momoPath, deadlineMs = 15_000L, maxBytes = 6 * 1024 * 1024, accept = "image/*")
                    }
                    if (bytes.isNotEmpty()) {
                        val tmp = File(context.filesDir, "cover_momo.tmp")
                        FileOutputStream(tmp).use { it.write(bytes) }
                        tmp.renameTo(targetCover)
                        srcMarker.writeText(momoPath)
                    }
                }
            }
        }
        return ReadingStandbyRenderer.hasCover(context)
    }

    private fun copyTweaksAssets(context: Context): String {
        val dir = File(context.cacheDir, "tweaks_scripts").apply { mkdirs() }
        val names = context.assets.list("tweaks") ?: emptyArray()
        for (name in names) {
            context.assets.open("tweaks/$name").use { input ->
                FileOutputStream(File(dir, name)).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return dir.absolutePath
    }
}
