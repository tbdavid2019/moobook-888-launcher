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
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

data class ReadingStatsSnapshot(
    val r7: String,
    val r30: String,
    val streak: Int,
    val todayMin: Int,
    val weekMin: Int,
    val monthMin: Int,
    val dateIso: String
)

data class UsageEventSample(
    val packageName: String,
    val eventType: Int,
    val timeStamp: Long
)

/**
 * Pure JVM-testable aggregation rules for 30-day reading statistics & streak calculation,
 * with explicit date alignment so local UsageStats and optional HA data merge by calendar date
 * without ever shifting yesterday's minutes into today.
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
    const val DAYS_WINDOW = 30
    /** Guard only for unclosed/stale trailing segments lacking a pause/screen-off event. */
    const val MAX_UNCLOSED_SEGMENT_MS = 30L * 60_000L
    /** Sanity ceiling for a single explicitly closed continuous session (prevents clock-jump distortion). */
    const val MAX_CLOSED_SEGMENT_MS = 4L * 60L * 60_000L

    fun parseCsvMinutes(raw: String, expectedDays: Int = DAYS_WINDOW): List<Int> {
        if (raw.isBlank()) return List(expectedDays) { 0 }
        val parsed = raw.split(",").map { it.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0 }
        return when {
            parsed.size == expectedDays -> parsed
            parsed.size > expectedDays -> parsed.takeLast(expectedDays)
            else -> List(expectedDays - parsed.size) { 0 } + parsed
        }
    }

    /**
     * Re-aligns a positional [days]-day CSV (oldest..newest) recorded on [storedDateIso] to [today].
     * If [storedDateIso] is blank/invalid or in the future, returns all zeros so stale undated
     * snapshots cannot shift yesterday's reading into today.
     */
    fun alignCsvToDate(
        rawCsv: String,
        storedDateIso: String,
        today: LocalDate,
        days: Int = DAYS_WINDOW
    ): List<Int> {
        if (rawCsv.isBlank() || storedDateIso.isBlank()) return List(days) { 0 }
        val storedDate = runCatching { LocalDate.parse(storedDateIso.trim()) }.getOrNull()
            ?: return List(days) { 0 }
        val shift = ChronoUnit.DAYS.between(storedDate, today).toInt()
        if (shift < 0 || shift >= days) return List(days) { 0 }
        val base = parseCsvMinutes(rawCsv, days)
        if (shift == 0) return base
        return base.drop(shift) + List(shift) { 0 }
    }

    fun mergeDailyMinutes(a: List<Int>, b: List<Int>): List<Int> {
        val len = maxOf(a.size, b.size)
        val left = if (a.size < len) List(len - a.size) { 0 } + a else a
        val right = if (b.size < len) List(len - b.size) { 0 } + b else b
        return List(len) { idx -> maxOf(left[idx], right[idx]) }
    }

    fun buildSnapshot(
        dailyMillis: Map<LocalDate, Long>,
        today: LocalDate,
        externalR30: String = "",
        externalDateIso: String = ""
    ): ReadingStatsSnapshot {
        val local30 = (DAYS_WINDOW - 1 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            ((dailyMillis[day] ?: 0L) / 60_000L).toInt().coerceIn(0, 1440)
        }
        val alignedExternal = alignCsvToDate(externalR30, externalDateIso, today, DAYS_WINDOW)
        val merged30 = mergeDailyMinutes(local30, alignedExternal)
        return snapshotFromMerged(merged30, today)
    }

    fun mergeDatedSources(
        localR30: String,
        localDateIso: String,
        haR30: String,
        haDateIso: String,
        today: LocalDate
    ): ReadingStatsSnapshot {
        val alignedLocal = alignCsvToDate(localR30, localDateIso, today, DAYS_WINDOW)
        val alignedHa = alignCsvToDate(haR30, haDateIso, today, DAYS_WINDOW)
        val merged = mergeDailyMinutes(alignedLocal, alignedHa)
        return snapshotFromMerged(merged, today)
    }

    fun snapshotFromMerged(merged30: List<Int>, today: LocalDate): ReadingStatsSnapshot {
        val norm = when {
            merged30.size == DAYS_WINDOW -> merged30
            merged30.size > DAYS_WINDOW -> merged30.takeLast(DAYS_WINDOW)
            else -> List(DAYS_WINDOW - merged30.size) { 0 } + merged30
        }
        val last7 = norm.takeLast(7)
        return ReadingStatsSnapshot(
            r7 = last7.joinToString(","),
            r30 = norm.joinToString(","),
            streak = computeStreak(norm),
            todayMin = norm.lastOrNull() ?: 0,
            weekMin = last7.sum(),
            monthMin = norm.sum(),
            dateIso = today.toString()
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

    /**
     * Preserves an HA streak longer than the 30-day CSV window using the HA daily totals to verify
     * the actual last qualifying reading day (`>= 5 min`):
     * - If HA's aligned history shows yesterday qualified (`haYesterdayMin >= 5`), the streak is still
     *   alive today; if HA didn't yet count today (`haTodayMin < 5`) while merged `todayMin >= 5`,
     *   extend `haStreak + 1`.
     * - If HA's aligned history shows yesterday did NOT qualify (`haYesterdayMin < 5`), the prior
     *   multi-day streak was broken (unless HA itself already counted today via `haTodayMin >= 5`).
     */
    fun resolveEffectiveStreak(
        merged30Streak: Int,
        haStreak: Int,
        haR30: String,
        haDateIso: String,
        today: LocalDate,
        todayMin: Int
    ): Int {
        if (haStreak <= merged30Streak || haDateIso.isBlank()) return merged30Streak
        val haDate = runCatching { LocalDate.parse(haDateIso.trim()) }.getOrNull() ?: return merged30Streak
        val gap = ChronoUnit.DAYS.between(haDate, today)
        if (gap < 0L || gap > 1L) return merged30Streak

        val alignedHa = alignCsvToDate(haR30, haDateIso, today, DAYS_WINDOW)
        val haYesterdayMin = alignedHa.getOrElse(DAYS_WINDOW - 2) { 0 }
        val haTodayMin = alignedHa.getOrElse(DAYS_WINDOW - 1) { 0 }

        return when {
            haTodayMin >= STREAK_MIN_MINUTES -> maxOf(merged30Streak, haStreak)
            haYesterdayMin >= STREAK_MIN_MINUTES ->
                maxOf(merged30Streak, if (todayMin >= STREAK_MIN_MINUTES) haStreak + 1 else haStreak)
            else -> merged30Streak
        }
    }

    /**
     * Overlays a 7-day HA update (`r7`) onto an existing dated 30-day HA history so older HA-only
     * days (days -29..-7) are preserved rather than wiped to zero.
     */
    fun overlayR7OntoHaR30(
        existingHaR30: String,
        existingHaDateIso: String,
        incomingR7: String,
        incomingDate: LocalDate
    ): String {
        val base = alignCsvToDate(existingHaR30, existingHaDateIso, incomingDate, DAYS_WINDOW).toMutableList()
        val r7 = parseCsvMinutes(incomingR7, 7)
        for (i in 0 until 7) {
            base[DAYS_WINDOW - 7 + i] = r7[i]
        }
        return base.joinToString(",")
    }

    /**
     * Accumulates foreground reading time across [events], splitting any segment that spans
     * local midnight into the respective calendar days.
     * - Properly closed segments (PAUSED / STOPPED / SCREEN_NON_INTERACTIVE / app switch) preserve
     *   their full duration (up to [MAX_CLOSED_SEGMENT_MS] for clock-jump safety).
     * - Unclosed trailing segments or duplicate RESUMED without an intervening pause are capped at
     *   [MAX_UNCLOSED_SEGMENT_MS] to prevent idle drift.
     */
    fun accumulateEventsByDay(
        events: List<UsageEventSample>,
        startMs: Long,
        endMs: Long,
        zone: ZoneId,
        readingPackages: Set<String> = READING_PACKAGES
    ): Map<LocalDate, Long> {
        if (endMs <= startMs) return emptyMap()
        val totals = linkedMapOf<LocalDate, Long>()
        var activePkg: String? = null
        var activeStart = 0L

        fun addSegmentSplitByMidnight(fromMs: Long, toMs: Long, maxCapMs: Long) {
            if (toMs <= fromMs) return
            val clampedEnd = minOf(toMs, fromMs + maxCapMs)
            var cursor = fromMs
            while (cursor < clampedEnd) {
                val day = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
                val nextMidnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val chunkEnd = minOf(clampedEnd, nextMidnight)
                if (chunkEnd > cursor) {
                    val prev = totals[day] ?: 0L
                    totals[day] = (prev + (chunkEnd - cursor)).coerceAtMost(TimeUnit.HOURS.toMillis(24))
                }
                cursor = chunkEnd
            }
        }

        fun closeSegment(atMs: Long, explicitClose: Boolean) {
            val pkg = activePkg ?: return
            if (pkg in readingPackages && atMs > activeStart) {
                val cap = if (explicitClose) MAX_CLOSED_SEGMENT_MS else MAX_UNCLOSED_SEGMENT_MS
                addSegmentSplitByMidnight(activeStart, atMs, cap)
            }
            activePkg = null
            activeStart = 0L
        }

        for (ev in events) {
            val ts = ev.timeStamp.coerceIn(startMs, endMs)
            when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (activePkg == ev.packageName) {
                        // Repeated RESUMED for same package without pause: close stale segment safely and restart.
                        closeSegment(ts, explicitClose = false)
                    } else {
                        closeSegment(ts, explicitClose = true)
                    }
                    activePkg = ev.packageName
                    activeStart = ts
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (activePkg == ev.packageName) {
                        closeSegment(ts, explicitClose = true)
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN -> {
                    closeSegment(ts, explicitClose = true)
                }
            }
        }
        closeSegment(endMs, explicitClose = false)
        return totals
    }
}

object LocalReadingStats {
    private val mergeLock = Any()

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
        val ok = RootTweaks.su("appops set ${RootTweaks.shellQuote(context.packageName)} GET_USAGE_STATS allow")
        return ok && hasUsageAccess(context)
    }

    fun queryLocalDailyMillis(context: Context, zone: ZoneId = ZoneId.systemDefault()): Map<LocalDate, Long>? {
        if (!hasUsageAccess(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val nowMs = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val startOfTodayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val recentStartDay = today.minusDays(6)
        val recentStartMs = recentStartDay.atStartOfDay(zone).toInstant().toEpochMilli()
        val oldestDay = today.minusDays((ReadingStatsRules.DAYS_WINDOW - 1).toLong())
        val oldestMs = oldestDay.atStartOfDay(zone).toInstant().toEpochMilli()

        val dailyMs = linkedMapOf<LocalDate, Long>()

        // Past 29 completed days via daily buckets (fallback whenever UsageEvents were pruned by OS)
        val dailyStats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, oldestMs, startOfTodayMs)
        }.getOrNull().orEmpty()
        for (item in dailyStats) {
            val pkg = item.packageName ?: continue
            if (pkg !in ReadingStatsRules.READING_PACKAGES) continue
            val fg = item.totalTimeInForeground
            if (fg <= 0L) continue
            val startTs = item.firstTimeStamp
            val endTs = item.lastTimeStamp.coerceAtLeast(startTs)
            val midTs = startTs + (endTs - startTs) / 2L
            val bucketDay = Instant.ofEpochMilli(midTs).atZone(zone).toLocalDate()
            if (bucketDay.isBefore(oldestDay) || !bucketDay.isBefore(today)) continue
            val prev = dailyMs[bucketDay] ?: 0L
            dailyMs[bucketDay] = (prev + fg).coerceAtMost(TimeUnit.HOURS.toMillis(24))
        }

        // Last 7 days (including today): exact event-level segments split at local midnight;
        // for completed past days (-6..-1), take max with daily bucket so OS event pruning never erases bars.
        val samples = mutableListOf<UsageEventSample>()
        val events = runCatching { usm.queryEvents(recentStartMs, nowMs) }.getOrNull()
        if (events != null) {
            val ev = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                val pkg = ev.packageName ?: continue
                samples += UsageEventSample(pkg, ev.eventType, ev.timeStamp)
            }
        }
        val recentByDay = ReadingStatsRules.accumulateEventsByDay(samples, recentStartMs, nowMs, zone)
        for ((day, ms) in recentByDay) {
            if (!day.isBefore(recentStartDay) && day.isBefore(today)) {
                dailyMs[day] = maxOf(dailyMs[day] ?: 0L, ms)
            } else if (day == today) {
                dailyMs[today] = ms
            }
        }
        // Always ensure today has an explicit entry (even 0) so stale data never lingers
        dailyMs.putIfAbsent(today, 0L)
        return dailyMs
    }

    /**
     * Queries local UsageStats, stores dated `local_r30`/`local_r30_date`, merges by calendar date
     * with any stored HA history (`ha_r30`/`ha_r30_date`/`ha_streak`), and publishes merged `r7`/`r30`/`streak`.
     */
    fun syncToHaPrefs(context: Context): ReadingStatsSnapshot? {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dailyMs = queryLocalDailyMillis(context, zone) ?: return null
        val localOnly = ReadingStatsRules.buildSnapshot(dailyMs, today)

        val merged = synchronized(mergeLock) {
            val prefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
            val haR30 = prefs.getString("ha_r30", "").orEmpty()
            val haDate = prefs.getString("ha_r30_date", "").orEmpty()
            val haStreak = prefs.getInt("ha_streak", 0)
            val snap = ReadingStatsRules.mergeDatedSources(
                localR30 = localOnly.r30,
                localDateIso = today.toString(),
                haR30 = haR30,
                haDateIso = haDate,
                today = today
            )
            val effectiveStreak = ReadingStatsRules.resolveEffectiveStreak(
                merged30Streak = snap.streak,
                haStreak = haStreak,
                haR30 = haR30,
                haDateIso = haDate,
                today = today,
                todayMin = snap.todayMin
            )
            val finalSnap = snap.copy(streak = effectiveStreak)
            prefs.edit()
                .putString("local_r30", localOnly.r30)
                .putString("local_r30_date", today.toString())
                .putString("r7", finalSnap.r7)
                .putString("r30", finalSnap.r30)
                .putString("r30_date", finalSnap.dateIso)
                .putInt("streak", finalSnap.streak)
                .commit()
            finalSnap
        }
        HaCardWidget.notifyAllWidgets(context)
        return merged
    }

    /**
     * Merges an incoming HA reading broadcast (`r30` / `r7` / `streak`) with dated local stats
     * so HA updates never clobber local-only readers (e.g. Kobo / Moon+ Reader).
     */
    fun mergeIncomingHaReading(
        context: Context,
        haR30: String?,
        haR7: String?,
        haStreak: Int?,
        haDateIso: String?
    ) {
        if (haR30.isNullOrBlank() && haR7.isNullOrBlank()) return
        val today = LocalDate.now()
        val resolvedHaDate = haDateIso?.trim()?.takeIf {
            runCatching { LocalDate.parse(it) }.isSuccess
        } ?: today.toString()
        val resolvedHaLocalDate = LocalDate.parse(resolvedHaDate)

        synchronized(mergeLock) {
            val prefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
            val prevHaR30 = prefs.getString("ha_r30", "").orEmpty()
            val prevHaDate = prefs.getString("ha_r30_date", "").orEmpty()
            val normalizedHaR30 = when {
                !haR30.isNullOrBlank() -> ReadingStatsRules.parseCsvMinutes(haR30, ReadingStatsRules.DAYS_WINDOW).joinToString(",")
                !haR7.isNullOrBlank() -> ReadingStatsRules.overlayR7OntoHaR30(prevHaR30, prevHaDate, haR7, resolvedHaLocalDate)
                else -> ""
            }
            val localR30 = prefs.getString("local_r30", "").orEmpty()
            val localDate = prefs.getString("local_r30_date", "").orEmpty()
            val merged = ReadingStatsRules.mergeDatedSources(
                localR30 = localR30,
                localDateIso = localDate,
                haR30 = normalizedHaR30,
                haDateIso = resolvedHaDate,
                today = today
            )
            val storedHaStreak = haStreak?.coerceAtLeast(0) ?: prefs.getInt("ha_streak", 0)
            val effectiveStreak = ReadingStatsRules.resolveEffectiveStreak(
                merged30Streak = merged.streak,
                haStreak = storedHaStreak,
                haR30 = normalizedHaR30,
                haDateIso = resolvedHaDate,
                today = today,
                todayMin = merged.todayMin
            )
            prefs.edit()
                .putString("ha_r30", normalizedHaR30)
                .putString("ha_r30_date", resolvedHaDate)
                .putInt("ha_streak", storedHaStreak)
                .putString("r7", merged.r7)
                .putString("r30", merged.r30)
                .putString("r30_date", merged.dateIso)
                .putInt("streak", effectiveStreak)
                .commit()
        }
    }
}
