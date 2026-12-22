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
        val minutes = when (intent.action) {
            ACTION_SET -> {
                val m = intent.getIntExtra("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
                prefs.edit().putInt("minutes", m).apply()
                m
            }
            ACTION_FIRE -> {
                val m = prefs.getInt("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
                if (isPlugged(context) || File(context.filesDir, "dash_always").exists()) {
                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "molauncher:dash")
                    wl?.acquire(45_000L)
                    runCatching {
                        FileOutputStream(File(context.filesDir, "alarm_tick")).use { out ->
                            out.write((System.currentTimeMillis() / 1000L).toString().toByteArray())
                        }
                    }
                    if (RootTweaks.getDashMode(context) >= 0) {
                        val pending = goAsync()
                        val appCtx = context.applicationContext
                        Thread {
                            try {
                                LocalReadingStats.syncToHaPrefs(appCtx)
                                RootTweaks.updateNextRefreshLabel(appCtx, m)
                                val style = appCtx.getSharedPreferences("hacard", Context.MODE_PRIVATE)
                                    .getString("style", "").orEmpty()
                                if (style == "cover") RootTweaks.syncLatestBookCover(appCtx)
                                val applied = RootTweaks.applyRenderedStandbyToSystem(
                                    appCtx,
                                    DevicePanelPrefs(appCtx).resolveActivePanel()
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
                m
            }
            else -> prefs.getInt("minutes", 0).coerceIn(0, MAX_INTERVAL_MINUTES)
        }
        schedule(context, minutes)
    }

    companion object {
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
            if (clamped <= 0) return
            val triggerAt = System.currentTimeMillis() + clamped.toLong() * 60_000L
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }
}
