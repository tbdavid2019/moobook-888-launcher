// molauncher contributors: added standalone local reading-time tracker via UsageStatsManager, 2026-12-22. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

data class ReadingStatsSnapshot(
    val r7: String,
    val r30: String,
    val streak: Int,
    val todayMin: Int,
    val weekMin: Int,
    val monthMin: Int
)

/**
 * Pure JVM-testable aggregation rules for 30-day reading statistics & streak calculation,
 * matching momobook-tune's `r7` / `r30` / `streak` format so local UsageStats and optional HA
 * data merge seamlessly.
 */
object ReadingStatsRules {
    val READING_PACKAGES: Set<String> = setOf(
        "com.hyread.reader.v3",
        "tw.ebookservice.voler",
        "tw.edu.nlpi.reader",
        "com.readmoo.mooreader.v2",
        "com.moan.momoeinkreader",
        "org.koreader.launcher",
        "org.koreader.launcher.fdroid",
        "com.bilingify.readest",
        "com.amazon.kindle",
        "com.onyx.galaxy.global.booxreader",
        "com.kobo.android",
        "com.flyersoft.moonreader",
        "com.flyersoft.moonreaderp"
    )

    const val STREAK_MIN_MINUTES = 5
    const val MAX_UNINTERRUPTED_SEGMENT_MS = 30L * 60_000L

    fun parseCsvMinutes(raw: String, expectedDays: Int): List<Int> {
        if (raw.isBlank()) return List(expectedDays) { 0 }
        val parsed = raw.split(",").map { it.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0 }
        return when {
            parsed.size == expectedDays -> parsed
            parsed.size > expectedDays -> parsed.takeLast(expectedDays)
            else -> List(expectedDays - parsed.size) { 0 } + parsed
        }
    }

    fun mergeDailyMinutes(local: List<Int>, external: List<Int>): List<Int> {
        val len = maxOf(local.size, external.size)
        val a = if (local.size < len) List(len - local.size) { 0 } + local else local
        val b = if (external.size < len) List(len - external.size) { 0 } + external else external
        return List(len) { idx -> maxOf(a[idx], b[idx]) }
    }

    fun buildSnapshot(
        dailyMillis: Map<LocalDate, Long>,
        today: LocalDate,
        existingR30: String = ""
    ): ReadingStatsSnapshot {
        val local30 = (29 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            ((dailyMillis[day] ?: 0L) / 60_000L).toInt().coerceAtLeast(0)
        }
        val merged30 = if (existingR30.isNotBlank()) {
            mergeDailyMinutes(local30, parseCsvMinutes(existingR30, 30))
        } else {
            local30
        }
        val last7 = merged30.takeLast(7)
        val streak = computeStreak(merged30)
        return ReadingStatsSnapshot(
            r7 = last7.joinToString(","),
            r30 = merged30.joinToString(","),
            streak = streak,
            todayMin = merged30.lastOrNull() ?: 0,
            weekMin = last7.sum(),
            monthMin = merged30.sum()
        )
    }

    /**
     * Counts consecutive days with >= 5 minutes of reading ending today.
     * If today hasn't reached 5 minutes yet, preserves yesterday's ongoing streak.
     */
    fun computeStreak(daysOldestFirst: List<Int>): Int {
        if (daysOldestFirst.isEmpty()) return 0
        var streak = 0
        for (i in daysOldestFirst.lastIndex downTo 0) {
            val mins = daysOldestFirst[i]
            if (mins >= STREAK_MIN_MINUTES) {
                streak++
            } else if (i < daysOldestFirst.lastIndex) {
                break
            }
        }
        return streak
    }
}

object LocalReadingStats {
    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun grantUsageAccessViaRoot(context: Context): Boolean {
        val ok = RootTweaks.su("appops set ${context.packageName} GET_USAGE_STATS allow")
        return ok && hasUsageAccess(context)
    }

    fun querySnapshot(context: Context): ReadingStatsSnapshot? {
        if (!hasUsageAccess(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val startOfTodayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val start30Ms = today.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()

        val dailyMs = linkedMapOf<LocalDate, Long>()

        // Past 29 days via fast daily usage buckets
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start30Ms, startOfTodayMs)
        }.getOrDefault(emptyList())
        for (item in stats) {
            val pkg = item.packageName ?: continue
            if (pkg !in ReadingStatsRules.READING_PACKAGES) continue
            val fg = item.totalTimeInForeground
            if (fg <= 0L) continue
            val bucketDay = Instant.ofEpochMilli(item.lastTimeStamp.coerceAtLeast(item.firstTimeStamp))
                .atZone(zone)
                .toLocalDate()
            if (bucketDay.isBefore(today.minusDays(29)) || !bucketDay.isBefore(today)) continue
            dailyMs[bucketDay] = (dailyMs[bucketDay] ?: 0L) + fg
        }

        // Today via UsageEvents for real-time minute accuracy the moment the user returns to Home
        val todayMs = queryForegroundMsFromEvents(usm, startOfTodayMs, nowMs)
        if (todayMs > 0L) {
            dailyMs[today] = todayMs
        }

        val prefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        val existingR30 = prefs.getString("r30", "").orEmpty()
        return ReadingStatsRules.buildSnapshot(dailyMs, today, existingR30)
    }

    private fun queryForegroundMsFromEvents(usm: UsageStatsManager, startMs: Long, endMs: Long): Long {
        if (endMs <= startMs) return 0L
        val events = runCatching { usm.queryEvents(startMs, endMs) }.getOrNull() ?: return 0L
        val ev = UsageEvents.Event()
        var activePkg: String? = null
        var activeStart = 0L
        var totalMs = 0L

        fun closeSegment(atMs: Long) {
            val pkg = activePkg ?: return
            if (pkg in ReadingStatsRules.READING_PACKAGES && atMs > activeStart) {
                val delta = (atMs - activeStart).coerceAtMost(ReadingStatsRules.MAX_UNINTERRUPTED_SEGMENT_MS)
                totalMs += delta
            }
            activePkg = null
            activeStart = 0L
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            val ts = ev.timeStamp.coerceIn(startMs, endMs)
            when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (activePkg != ev.packageName) {
                        closeSegment(ts)
                        activePkg = ev.packageName
                        activeStart = ts
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (activePkg == ev.packageName) {
                        closeSegment(ts)
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN -> {
                    closeSegment(ts)
                }
            }
        }
        closeSegment(endMs)
        return totalMs.coerceAtMost(TimeUnit.HOURS.toMillis(24))
    }

    fun syncToHaPrefs(context: Context): ReadingStatsSnapshot? {
        val snap = querySnapshot(context) ?: return null
        val prefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("r7", snap.r7)
            .putString("r30", snap.r30)
            .putInt("streak", snap.streak)
            .commit()
        HaCardWidget.notifyAllWidgets(context)
        return snap
    }
}
