// molauncher contributors: added root system tweaks for momoBOOK (boost, contrast, keys, gesture, HyRead fix, HA standby), 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.Context
import android.content.Intent
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

object RootTweaks {
    private const val FAST_SCRIPT = "/data/adb/service.d/momotune-fast.sh"
    private const val FAST_ORIG_FILE = "/data/local/tmp/momotune-fast-orig.txt"
    private const val CPU_MIN = "/sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq"
    private const val GPU_MIN = "/sys/class/devfreq/fde60000.gpu/min_freq"
    private const val FTS_GESTURE_MODE = "/sys/devices/platform/fe5a0000.i2c/i2c-1/1-0038/fts_gesture_mode"
    private const val HA_DIR = "/data/adb/momobook-ha"

    /** Serializes standby rendering, cover copying, and `/data/mogu/dash.png` publishing. */
    val standbyLock = Any()

    /** Single-quotes an arbitrary argument safely for POSIX sh / Android mksh. */
    fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

    private val ALLOWED_COVER_PREFIXES = listOf(
        "/data/data/com.moan.momoeinkreader/",
        "/data/user/0/com.moan.momoeinkreader/",
        "/sdcard/",
        "/storage/emulated/0/"
    )

    fun isSafeLocalCoverPath(path: String): Boolean {
        if (path.isBlank() || path.any { it.code < 0x20 || it.code == 0x7F }) return false
        val normalized = runCatching { File(path).canonicalPath }.getOrNull() ?: return false
        if (".." in path.split('/', '\\')) return false
        return ALLOWED_COVER_PREFIXES.any { prefix -> normalized.startsWith(prefix) }
    }

    fun resolveSafeRemoteAddress(rawUrl: String): Pair<java.net.URL, java.net.InetAddress>? {
        val url = runCatching { java.net.URL(rawUrl) }.getOrNull() ?: return null
        if (!url.protocol.equals("https", ignoreCase = true)) return null
        val host = url.host?.trim().orEmpty()
        if (host.isEmpty() || host.equals("localhost", ignoreCase = true)) return null
        val addrs = runCatching { java.net.InetAddress.getAllByName(host) }.getOrNull() ?: return null
        if (addrs.isEmpty()) return null
        val allPublic = addrs.none { addr ->
            addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isMulticastAddress
        }
        if (!allPublic) return null
        return url to addrs.first()
    }

    fun isSafeRemoteCoverUrl(rawUrl: String): Boolean = resolveSafeRemoteAddress(rawUrl) != null

    /**
     * Fetches an HTTPS cover image without DNS-rebinding TOCTOU or unvalidated redirects:
     * resolves and validates the public IP once per hop, pins the socket connection to that exact
     * IP while preserving TLS SNI/hostname verification, and caps redirects/size/time.
     */
    private fun fetchSafeRemoteCoverBytes(initialUrl: String, maxBytes: Int = 6 * 1024 * 1024): ByteArray? {
        val deadlineMs = android.os.SystemClock.elapsedRealtime() + 15_000L
        var currentUrl = initialUrl
        for (hop in 0..3) {
            val (url, pinnedAddr) = resolveSafeRemoteAddress(currentUrl) ?: return null
            val remainingMs = (deadlineMs - android.os.SystemClock.elapsedRealtime()).toInt()
            if (remainingMs <= 500) return null
            val conn = (url.openConnection() as? javax.net.ssl.HttpsURLConnection) ?: return null
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = minOf(8_000, remainingMs)
                conn.readTimeout = minOf(8_000, remainingMs)
                conn.setRequestProperty("Accept", "image/*")
                val defaultFactory = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()
                val targetHost = url.host
                val targetPort = if (url.port > 0) url.port else 443
                conn.sslSocketFactory = object : javax.net.ssl.SSLSocketFactory() {
                    override fun getDefaultCipherSuites(): Array<String> = defaultFactory.defaultCipherSuites
                    override fun getSupportedCipherSuites(): Array<String> = defaultFactory.supportedCipherSuites
                    private fun connectPinned(): java.net.Socket {
                        val raw = java.net.Socket()
                        raw.connect(java.net.InetSocketAddress(pinnedAddr, targetPort), minOf(8_000, remainingMs))
                        return defaultFactory.createSocket(raw, targetHost, targetPort, true)
                    }
                    override fun createSocket(s: java.net.Socket?, host: String?, port: Int, autoClose: Boolean): java.net.Socket =
                        defaultFactory.createSocket(s, targetHost, port, autoClose)
                    override fun createSocket(host: String?, port: Int): java.net.Socket = connectPinned()
                    override fun createSocket(host: String?, port: Int, localHost: java.net.InetAddress?, localPort: Int): java.net.Socket = connectPinned()
                    override fun createSocket(host: java.net.InetAddress?, port: Int): java.net.Socket = connectPinned()
                    override fun createSocket(address: java.net.InetAddress?, port: Int, localAddress: java.net.InetAddress?, localPort: Int): java.net.Socket = connectPinned()
                }
                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val loc = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (loc.isEmpty()) return null
                    currentUrl = java.net.URL(url, loc).toString()
                    continue
                }
                if (code !in 200..299) return null
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                conn.inputStream.use { input ->
                    while (true) {
                        if (android.os.SystemClock.elapsedRealtime() > deadlineMs) return null
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (out.size() + n > maxBytes) return null
                        out.write(buf, 0, n)
                    }
                }
                return out.toByteArray()
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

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

    fun hasKnownSuBinary(): Boolean =
        listOf("/debug_ramdisk/su", "/system/bin/su", "/system/xbin/su").any { File(it).canExecute() }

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
                "if [ -d $HA_DIR ]; then echo ha_dir=1; [ -f $HA_DIR/dash_always ] && echo dash_always=1 || echo dash_always=0; else echo ha_dir=0; fi"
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
        } else {
            dashAlarm.edit().putInt("minutes", 0).apply()
            DashAlarmReceiver.schedule(context, 0)
        }
        if (map["ha_dir"] == "1") {
            val haDashAlways = map["dash_always"] == "1"
            val localFlag = File(context.filesDir, "dash_always")
            runCatching {
                if (haDashAlways) localFlag.createNewFile() else localFlag.delete()
            }
            prefs.edit().putBoolean("dash_always", haDashAlways).apply()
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
        val qCache = shellQuote(cacheDir)
        val sd = "/data/adb/service.d"
        val klDir = "/data/system/devices/keylayout"
        val rebind = "echo gpio-keys > /sys/bus/platform/drivers/gpio-keys/unbind 2>/dev/null; sleep 1; echo gpio-keys > /sys/bus/platform/drivers/gpio-keys/bind 2>/dev/null; "

        val cmd = when (name) {
            "keys" -> if (enabled) {
                "mkdir -p $klDir $sd && cp $qCache/gpio-keys.kl '$klDir/' && chown -R system:system /data/system/devices && chmod 644 '$klDir/gpio-keys.kl' && restorecon -R /data/system/devices && " +
                    "pkill -f 'service.d/momo-key[s]' 2>/dev/null || true; " +
                    "cp $qCache/momo-keys.sh '$sd/' && chmod 755 '$sd/momo-keys.sh' && $rebind" +
                    "(nohup sh '$sd/momo-keys.sh' </dev/null >/dev/null 2>&1 &)"
            } else {
                // Bracket prevents pkill -f from matching this su -c shell command itself.
                "n=momo-key; pkill -f 'service.d/momo-key[s]' 2>/dev/null; rm -f '$klDir/gpio-keys.kl' '$sd/'\${n}s.sh; $rebind true"
            }
            "gesture" -> if (enabled) {
                "mkdir -p $sd && pkill -f 'service.d/momo-gestur[e]' 2>/dev/null || true; " +
                    "cp $qCache/momo-gesture.sh '$sd/' && chmod 755 '$sd/momo-gesture.sh' && " +
                    "{ [ -f /data/adb/momo-gesture.conf ] || cp $qCache/momo-gesture.conf /data/adb/; } && " +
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
        val cmd = if (enabled) {
            "if [ -d $HA_DIR ]; then touch $HA_DIR/dash_always; fi"
        } else {
            "if [ -d $HA_DIR ]; then rm -f $HA_DIR/dash_always; fi"
        }
        val rootOk = su(cmd)
        if (!rootOk) return false

        val localFlag = File(context.filesDir, "dash_always")
        runCatching {
            if (enabled) localFlag.createNewFile() else localFlag.delete()
        }
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putBoolean("dash_always", enabled).apply()
        val minutes = getDashMode(context)
        if (minutes > 0) {
            updateNextRefreshLabel(context, minutes)
            applyRenderedStandbyToSystem(context, DevicePanelPrefs(context).resolveActivePanel(), requireDashActive = true)
        }
        return true
    }

    /**
     * Updates the standby footer's `next` timestamp using the actual scheduled alarm time when
     * available, falling back to `now + minutes` only if no future trigger is recorded yet.
     */
    fun updateNextRefreshLabel(context: Context, minutes: Int) {
        val haPrefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        val shouldShowNext = minutes > 0 && (DashAlarmReceiver.isPlugged(context) || isDashAlwaysOn(context))
        val nextText = if (shouldShowNext) {
            val scheduledMs = context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE)
                .getLong("next_trigger_ms", 0L)
            val nowMs = System.currentTimeMillis()
            val targetMs = if (scheduledMs > nowMs + 10_000L) scheduledMs else nowMs + minutes.toLong() * 60_000L
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = targetMs }
            String.format(java.util.Locale.ROOT, "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
        } else {
            ""
        }
        haPrefs.edit().putString("next", nextText).commit()
    }

    fun setDashMode(context: Context, minutes: Int, panelType: PanelType? = null): Boolean = synchronized(standbyLock) {
        val prevDash = getDashMode(context)
        val cmd = if (minutes < 0) {
            "rm -f $HA_DIR/dash 2>/dev/null || true; " +
                "resetprop -p --delete persist.sys.mogu.wallpaper 2>/dev/null || true; " +
                "setprop persist.sys.mogu.wallpaper data/mogu/1315464001.png"
        } else {
            "if [ -d $HA_DIR ]; then echo $minutes > $HA_DIR/dash; fi"
        }
        if (!su(cmd)) return false

        if (minutes >= 0) {
            DashAlarmReceiver.schedule(context, minutes)
            LocalReadingStats.syncToHaPrefs(context)
            updateNextRefreshLabel(context, minutes)
            val style = context.getSharedPreferences("hacard", Context.MODE_PRIVATE).getString("style", "").orEmpty()
            if (style == "cover") syncLatestBookCover(context)
            if (!applyRenderedStandbyToSystem(context, panelType, requireDashActive = false)) {
                // Roll back alarm & HA dash file on failure so state never diverges
                DashAlarmReceiver.schedule(context, prevDash.coerceAtLeast(0))
                val rollback = if (prevDash < 0) {
                    "rm -f $HA_DIR/dash 2>/dev/null || true"
                } else {
                    "if [ -d $HA_DIR ]; then echo $prevDash > $HA_DIR/dash; fi"
                }
                su(rollback)
                return false
            }
        } else {
            context.getSharedPreferences("hacard", Context.MODE_PRIVATE).edit().putString("next", "").commit()
            DashAlarmReceiver.schedule(context, 0)
        }
        context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putInt("dash", minutes).apply()
        context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE).edit().putInt("minutes", minutes.coerceAtLeast(0)).apply()
        true
    }

    private val systemUiSeq = AtomicInteger(0)

    /**
     * Publishes a rendered standby PNG without root on momoBOOK V06 SystemUI by staging
     * into `/storage/emulated/0/openbookcover/molauncher-standby-<ts>-<seq>.png` and sending
     * `com.moan.set_cover_wallpaper` to `com.android.systemui`.
     */
    fun publishViaSystemUiBroadcast(context: Context, rendered: File): Boolean = synchronized(standbyLock) {
        if (!rendered.isFile || rendered.length() <= 0L) return false
        val dir = File("/storage/emulated/0/openbookcover")
        if (!dir.isDirectory && !dir.mkdirs()) return false
        if (!dir.canWrite()) return false
        val seq = systemUiSeq.incrementAndGet()
        val dst = File(dir, "molauncher-standby-${System.currentTimeMillis() / 1000L}-$seq.png")
        val tmp = File(dir, ".molauncher-standby.tmp")
        val staged = runCatching {
            rendered.inputStream().use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            }
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            dir.listFiles()?.forEach { old ->
                if (old.isFile && old.name != dst.name && old.name.startsWith("molauncher-standby-") && old.name.endsWith(".png")) {
                    old.delete()
                }
            }
            dst.isFile && dst.length() > 0L
        }.getOrElse {
            runCatching { tmp.delete() }
            false
        }
        if (!staged) return false
        return runCatching {
            val intent = Intent("com.moan.set_cover_wallpaper")
                .setPackage("com.android.systemui")
                .putExtra("path", dst.absolutePath)
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }

    fun publishStandbyFile(
        rendered: File,
        requireDashActive: Boolean = false,
        context: Context? = null
    ): Boolean = synchronized(standbyLock) {
        if (requireDashActive && context != null && getDashMode(context) < 0) {
            return false
        }
        if (!rendered.isFile || rendered.length() <= 0L) return false
        val qSrc = shellQuote(rendered.absolutePath)
        val rootOk = su(
            "mkdir -p /data/mogu && " +
                "cp $qSrc /data/mogu/dash.tmp && " +
                "mv /data/mogu/dash.tmp /data/mogu/dash.png && " +
                "chown system:system /data/mogu/dash.png && " +
                "chmod 644 /data/mogu/dash.png && " +
                "(restorecon /data/mogu/dash.png 2>/dev/null || true) && " +
                "setprop persist.sys.mogu.wallpaper /data/mogu/dash.png"
        )
        if (rootOk) true else (context != null && publishViaSystemUiBroadcast(context, rendered))
    }

    fun applyRenderedStandbyToSystem(
        context: Context,
        panelType: PanelType?,
        requireDashActive: Boolean = false
    ): Boolean = synchronized(standbyLock) {
        if (requireDashActive && getDashMode(context) < 0) {
            return false
        }
        val rendered = runCatching {
            ReadingStandbyRenderer.render(context, panelType)
        }.getOrNull() ?: return false
        publishStandbyFile(rendered, requireDashActive = requireDashActive, context = context)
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

    fun sleepScreen(): Boolean = su("input keyevent KEYCODE_SLEEP")

    fun syncHyreadCoverIfPresent(context: Context): Boolean = syncLatestBookCover(context)

    /**
     * Syncs HyRead's latest cover, momoBOOK Reader's Room DB (`mybook-room.db`) + cover, and
     * newest KOReader highlight file (`metadata.*.lua`) for standby cover & excerpt modes.
     */
    fun syncLatestBookCover(context: Context): Boolean {
        val remoteUrlToFetch: String? = synchronized(standbyLock) {
            val qFilesDir = shellQuote(context.filesDir.absolutePath)
            su(
                "F=$qFilesDir; own=\$(stat -c %u:%g \"\$F\"); " +
                    "pf=/data/data/com.hyread.reader.v3/shared_prefs/HIBERNATE_PIC.xml; " +
                    "f=\$(sed -n 's:.*<string name=\"LastReadCover\">\\(.*\\)</string>.*:\\1:p' \"\$pf\" 2>/dev/null); " +
                    "if [ -n \"\$f\" ] && [ -f \"\$f\" ] && [ ! -L \"\$f\" ] && [ -s \"\$f\" ]; then " +
                    "cp \"\$f\" \"\$F/cover.tmp\" && mv \"\$F/cover.tmp\" \"\$F/cover.jpg\" && chown \"\$own\" \"\$F/cover.jpg\" && chmod 600 \"\$F/cover.jpg\"; " +
                    "fi; " +
                    "[ -f \"\$F/cover.jpg\" ] && [ -f \"\$pf\" ] && touch -r \"\$pf\" \"\$F/cover.jpg\"; " +
                    "db=/data/data/com.moan.momoeinkreader/databases/mybook-room.db; " +
                    "if [ -f \"\$db\" ]; then " +
                    "for x in '' -wal -shm; do " +
                    "if [ -f \"\$db\$x\" ]; then cp \"\$db\$x\" \"\$F/momo.db\$x.tmp\" && mv \"\$F/momo.db\$x.tmp\" \"\$F/momo.db\$x\" && chown \"\$own\" \"\$F/momo.db\$x\" && chmod 600 \"\$F/momo.db\$x\"; " +
                    "else rm -f \"\$F/momo.db\$x\"; fi; " +
                    "done; " +
                    "fi; " +
                    "klua=\$(ls -t /sdcard/Books/*.sdr/metadata.*.lua /sdcard/*.sdr/metadata.*.lua /sdcard/Download/*.sdr/metadata.*.lua 2>/dev/null | head -n 1); " +
                    "if [ -n \"\$klua\" ] && [ -f \"\$klua\" ]; then " +
                    "cp \"\$klua\" \"\$F/koreader_latest.tmp\" && mv \"\$F/koreader_latest.tmp\" \"\$F/koreader_latest.lua\" && chown \"\$own\" \"\$F/koreader_latest.lua\" && chmod 600 \"\$F/koreader_latest.lua\"; " +
                    "fi; true"
            )
            ReadingStandbyRenderer.pickCover(context)
            val momoPathFile = File(context.filesDir, "momo_cover_path")
            val momoPath = runCatching { momoPathFile.takeIf { it.isFile }?.readText()?.trim().orEmpty() }.getOrDefault("")
            if (momoPath.startsWith("/")) {
                if (isSafeLocalCoverPath(momoPath)) {
                    val qMomoPath = shellQuote(momoPath)
                    su(
                        "F=$qFilesDir; own=\$(stat -c %u:%g \"\$F\"); " +
                            "if [ -f $qMomoPath ] && [ ! -L $qMomoPath ] && [ -s $qMomoPath ]; then " +
                            "cp $qMomoPath \"\$F/cover_momo.tmp\" && mv \"\$F/cover_momo.tmp\" \"\$F/cover_momo.jpg\" && chown \"\$own\" \"\$F/cover_momo.jpg\" && chmod 600 \"\$F/cover_momo.jpg\"; " +
                            "fi; true"
                    )
                }
                null
            } else if (momoPath.startsWith("https://", ignoreCase = true)) {
                val srcMarker = File(context.filesDir, "cover_momo.src")
                val targetCover = File(context.filesDir, "cover_momo.jpg")
                val cachedUrl = runCatching { srcMarker.takeIf { it.isFile }?.readText()?.trim().orEmpty() }.getOrDefault("")
                if (cachedUrl != momoPath || targetCover.length() == 0L) momoPath else null
            } else {
                null
            }
        }

        if (remoteUrlToFetch != null) {
            val bytes = runCatching { fetchSafeRemoteCoverBytes(remoteUrlToFetch) }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                synchronized(standbyLock) {
                    val momoPathFile = File(context.filesDir, "momo_cover_path")
                    val latestRequested = runCatching { momoPathFile.takeIf { it.isFile }?.readText()?.trim().orEmpty() }.getOrDefault("")
                    if (latestRequested == remoteUrlToFetch) {
                        val srcMarker = File(context.filesDir, "cover_momo.src")
                        val targetCover = File(context.filesDir, "cover_momo.jpg")
                        val tmp = File.createTempFile("cover_momo_", ".tmp", context.filesDir)
                        try {
                            FileOutputStream(tmp).use { it.write(bytes) }
                            if (!tmp.renameTo(targetCover)) {
                                tmp.copyTo(targetCover, overwrite = true)
                                tmp.delete()
                            }
                            srcMarker.writeText(remoteUrlToFetch)
                        } catch (_: Exception) {
                            tmp.delete()
                        }
                    }
                }
            }
        }
        return synchronized(standbyLock) { ReadingStandbyRenderer.hasCover(context) }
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
