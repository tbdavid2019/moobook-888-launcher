// molauncher contributors: added stand-mode wake alarm for dynamic standby updates (adapted from momobook-tune), 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.io.FileOutputStream

class DashAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE)
        when (intent.action) {
            ACTION_SET -> {
                val m = intent.getIntExtra("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
                prefs.edit().putInt("minutes", m).apply()
                // Sync launcher dash mode when provisioned by HA script (`setup_ha_bridge.sh --dash N`)
                val rtPrefs = context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE)
                if (m > 0 || rtPrefs.getInt("dash", -1) < 0) {
                    rtPrefs.edit().putInt("dash", m).apply()
                }
                schedule(context, m)
            }
            ACTION_FIRE -> {
                val m = prefs.getInt("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
                val dashMode = RootTweaks.getDashMode(context)
                if (dashMode < 0 || m <= 0) {
                    schedule(context, 0)
                    return
                }
                // Schedule next alarm first so next_trigger_ms reflects the upcoming wake time
                schedule(context, m)
                if (isPlugged(context) || RootTweaks.isDashAlwaysOn(context)) {
                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "molauncher:dash")
                    wl?.acquire(60_000L)
                    runCatching {
                        FileOutputStream(File(context.filesDir, "alarm_tick")).use { out ->
                            out.write((System.currentTimeMillis() / 1000L).toString().toByteArray())
                        }
                    }
                    val pending = goAsync()
                    val appCtx = context.applicationContext
                    Thread {
                        try {
                            LocalReadingStats.syncToHaPrefs(appCtx)
                            RootTweaks.updateNextRefreshLabel(appCtx, m)
                            val style = appCtx.getSharedPreferences("hacard", Context.MODE_PRIVATE)
                                .getString("style", "").orEmpty()
                            if (style == "cover" || style == "excerpt") RootTweaks.syncLatestBookCover(appCtx)
                            val applied = RootTweaks.applyRenderedStandbyToSystem(
                                appCtx,
                                DevicePanelPrefs(appCtx).resolveActivePanel(),
                                requireDashActive = true
                            )
                            if (applied) {
                                RootTweaks.wakeAndSleepForStandbyRefresh()
                            }
                        } finally {
                            if (wl?.isHeld == true) runCatching { wl.release() }
                            pending.finish()
                        }
                    }.start()
                }
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                val m = prefs.getInt("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
                schedule(context, m)
                ensureHomeOnUsbBoot(context)
            }
            else -> {
                val m = prefs.getInt("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
                schedule(context, m)
            }
        }
    }

    private fun ensureHomeOnUsbBoot(context: Context) {
        if (bootRecoveryChecked || DashboardActivity.isForegroundWindowFocused) return
        bootRecoveryChecked = true
        if (!RootTweaks.hasKnownSuBinary()) return
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolvedPkg = runCatching {
            context.packageManager.resolveActivity(homeIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
        if (resolvedPkg != context.packageName) return
        val pending = goAsync()
        Thread {
            try {
                // On momoBOOK, booting while plugged via USB can surface the factory USB prompt over HOME.
                Thread.sleep(1_200L)
                if (!DashboardActivity.isForegroundWindowFocused) {
                    RootTweaks.su(
                        "am start --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME " +
                            "-n local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity"
                    )
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        @Volatile
        private var bootRecoveryChecked: Boolean = false
        const val MAX_INTERVAL_MINUTES = 1440
        const val ACTION_SET = "local.momobook.dashboard.DASH_ALARM"
        const val ACTION_FIRE = "local.momobook.dashboard.DASH_FIRE"

        fun isPlugged(context: Context): Boolean {
            val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val plugged = b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            return plugged != 0
        }

        fun schedule(context: Context, minutes: Int) {
            val clamped = minutes.coerceIn(0, MAX_INTERVAL_MINUTES)
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_FIRE).setClass(context, DashAlarmReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
            val prefs = context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE)
            if (clamped <= 0) {
                prefs.edit().remove("next_trigger_ms").apply()
                return
            }
            val triggerAt = System.currentTimeMillis() + clamped.toLong() * 60_000L
            prefs.edit().putLong("next_trigger_ms", triggerAt).apply()
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }
}
