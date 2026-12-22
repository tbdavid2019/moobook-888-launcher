// molauncher contributors: added dynamic standby dashboard & book-cover renderer with mono/color support, 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.icu.util.ChineseCalendar
import android.os.BatteryManager
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Renders a 1264x1680 standby PNG (`files/standby_dash.png`) for momoBOOK:
 * - Dashboard mode: date, lunar calendar, ROC holiday countdown, weather, HA card, 7-day reading chart.
 * - Cover mode: HyRead or momoBOOK Reader latest book cover (with Kaleido 3 R3 on Color or grayscale on Mono) + bottom bar.
 */
object ReadingStandbyRenderer {
    const val W = 1264
    const val H = 1680
    private val WEEK = arrayOf("日", "一", "二", "三", "四", "五", "六")
    private val NUM = arrayOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")

    fun previewFile(context: Context): File = File(context.filesDir, "standby_dash.png")

    fun render(context: Context, panelType: PanelType?): File {
        val isColor = panelType == PanelType.COLOR
        val accent = if (isColor) Color.rgb(200, 40, 40) else Color.BLACK
        val p = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        var coverBitmap: Bitmap? = null
        var processedCover: Bitmap? = null
        try {
            val cv = Canvas(bmp)
            cv.drawColor(Color.WHITE)

            val fontChoice = runCatching { HomeThemePrefs(context).fontChoice }.getOrDefault(AppFontChoice.SYSTEM)
            val regular = resolveNativeAppTypeface(context, fontChoice, bold = false)
            val bold = resolveNativeAppTypeface(context, fontChoice, bold = true)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = regular
            }
            val x = 80f
            val now = Calendar.getInstance()

            val standbyStyle = p.getString("style", "").orEmpty()
            val coverFile = if (standbyStyle == "cover") pickCover(context) else null
            coverBitmap = coverFile?.takeIf { it.length() > 0L }?.let { decodeCoverBounded(it) }
            val alert = alertText(p.getString("title", "").orEmpty(), p.getString("body", "").orEmpty())

            if (coverBitmap != null) {
                processedCover = if (isColor) {
                    EinkImageProcessor.applyKaleido3R3(coverBitmap)
                } else {
                    EinkImageProcessor.toGrayscaleBitmap(coverBitmap)
                }
                drawCoverPage(context, cv, paint, regular, bold, p, now, processedCover, accent, isColor)
                if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
                return saveBitmap(context, bmp)
            }

        // Date header
        paint.typeface = bold
        paint.textSize = 150f
        cv.drawText("${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日", x, 230f, paint)
        paint.textSize = 90f
        val weekStr = "週${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]}"
        cv.drawText(weekStr, W - x - paint.measureText(weekStr), 230f, paint)
        paint.typeface = regular
        paint.textSize = 52f
        cv.drawText("農曆${formatLunar(now)}", x, 320f, paint)
        val hol = p.getString("holiday", "").orEmpty().ifEmpty { fallbackHoliday(context) }
        if (hol.isNotEmpty()) {
            paint.textSize = 46f
            cv.drawText(hol, W - x - paint.measureText(hol), 320f, paint)
        }

        // HA pinned message or low battery alert
        var msg = p.getString("message", "").orEmpty()
        val (batStr, batCap, batCharging) = resolveBattery(context, p)
        if (batCap < 20 && !batCharging) {
            msg = "電量 $batCap%，請充電"
        }
        var shift = 0f
        if (msg.isNotEmpty()) {
            val band = Paint().apply { color = accent }
            cv.drawRect(0f, 350f, W.toFloat(), 440f, band)
            paint.typeface = bold
            paint.textSize = 60f
            paint.color = Color.WHITE
            val m = if (msg.length > 22) msg.substring(0, 21) + "…" else msg
            cv.drawText(m, x, 418f, paint)
            paint.color = Color.BLACK
            shift = 90f
        }

        // Weather line
        val wx = p.getString("weather", "").orEmpty().ifEmpty { fallbackWeather(context) }
        var y = 430f + shift
        if (wx.isNotEmpty()) {
            paint.textSize = 60f
            paint.typeface = bold
            cv.drawText(wx, x, y, paint)
            y += 40f
        }
        drawDivider(cv, y + 10f)

        // HA status card
        val title = p.getString("title", "").orEmpty()
        val body = p.getString("body", "").orEmpty()
        y += 120f
        if (title.isNotEmpty()) {
            val bar = Paint().apply { color = accent }
            cv.drawRect(x, y - 70f, x + 16f, y + 6f, bar)
            paint.typeface = bold
            paint.textSize = 78f
            cv.drawText(title, x + 40f, y, paint)
            val time = p.getString("time", "").orEmpty()
            if (time.isNotEmpty()) {
                paint.typeface = regular
                paint.textSize = 44f
                val s = "資料 $time"
                cv.drawText(s, W - x - paint.measureText(s), y, paint)
            }
            y += 50f
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 5f
                color = Color.BLACK
            }
            val lines = if (body.isEmpty()) emptyArray() else body.split("|").toTypedArray()
            val rowH = if (shift > 0f) 92f else 100f
            val top = y
            val bottom = top + 40f + rowH * maxOf(lines.size, 1)
            cv.drawRoundRect(RectF(x, top, W - x, bottom), 28f, 28f, boxPaint)
            var ry = top + 40f + 70f
            for (line in lines) {
                val cols = line.split("　　", limit = 2)
                drawCell(cv, paint, regular, bold, cols[0].trim(), x + 50f, ry, accent, isColor)
                if (cols.size > 1) {
                    drawCell(cv, paint, regular, bold, cols[1].trim(), W / 2f + 20f, ry, accent, isColor)
                }
                ry += rowH
            }
            y = bottom
        }

        // Reading bar chart (expands nicely when no HA status card is active)
        val r7 = p.getString("r7", "").orEmpty()
        if (r7.isNotEmpty()) {
            val chartTop = if (title.isEmpty()) y + 60f else y + 105f
            val chartH = when {
                title.isEmpty() -> if (shift > 0f) 240f else 300f
                shift > 0f -> 110f
                else -> 140f
            }
            drawReadingChart(cv, paint, regular, bold, r7, p.getInt("streak", 0), p.getInt("goal", 30), chartTop, chartH, accent, isColor)
        }

        // Footer
        paint.typeface = regular
        paint.textSize = 44f
        paint.color = Color.BLACK
        var upd = String.format(Locale.ROOT, "待機畫面 %02d:%02d 更新", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
        val next = p.getString("next", "").orEmpty()
        if (next.isNotEmpty()) upd += "，下次 $next"
        val bat = batStr
        drawDivider(cv, H - 150f)
        cv.drawText(upd, x, H - 80f, paint)
        if (bat.isNotEmpty()) cv.drawText(bat, W - x - paint.measureText(bat), H - 80f, paint)

            if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
            return saveBitmap(context, bmp)
        } finally {
            if (processedCover != null && processedCover !== coverBitmap && !processedCover.isRecycled) {
                processedCover.recycle()
            }
            if (coverBitmap != null && !coverBitmap.isRecycled) {
                coverBitmap.recycle()
            }
            if (!bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    private fun decodeCoverBounded(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > W * 2 || bounds.outHeight / sample > H * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.path, opts)
    }

    fun alertText(title: String, body: String): String {
        val alerts = mutableListOf<String>()
        for (row in body.split("|")) {
            for (raw in row.split("　　")) {
                val it = raw.trim()
                if (it.startsWith("!")) alerts += it.substring(1)
            }
        }
        if (alerts.isEmpty()) return ""
        val prefix = if (title.isEmpty()) "" else "$title："
        return prefix + alerts.joinToString("、")
    }

    private fun drawAlarmBanner(cv: Canvas, paint: Paint, bold: Typeface, text: String, accent: Int) {
        val strokePaint = Paint().apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = 36f
        }
        cv.drawRect(18f, 18f, W - 18f, H - 18f, strokePaint)
        val fillPaint = Paint().apply {
            color = accent
            style = Paint.Style.FILL
        }
        cv.drawRect(0f, H - 150f, W.toFloat(), H.toFloat(), fillPaint)
        paint.typeface = bold
        paint.textSize = 56f
        paint.color = Color.WHITE
        var s = "⚠ $text"
        while (paint.measureText(s) > W - 120f && s.length > 4) {
            s = s.substring(0, s.length - 2) + "…"
        }
        cv.drawText(s, 60f, H - 62f, paint)
        paint.color = Color.BLACK
    }

    private fun drawCoverPage(
        context: Context,
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        p: SharedPreferences,
        now: Calendar,
        cb: Bitmap,
        accent: Int,
        isColor: Boolean
    ) {
        val x = 80f
        val barTop = H - 250f
        val sc = minOf((W - 80f) / cb.width, (barTop - 80f) / cb.height)
        val w = cb.width * sc
        val h = cb.height * sc
        val l = (W - w) / 2f
        val top = (barTop - h) / 2f
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        cv.drawBitmap(cb, null, RectF(l, top, l + w, top + h), bmpPaint)

        drawDivider(cv, barTop)
        paint.color = Color.BLACK
        paint.typeface = bold
        paint.textSize = 64f
        val date = "${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日 週${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]}"
        cv.drawText(date, x, barTop + 100f, paint)

        val r7 = p.getString("r7", "").orEmpty()
        if (r7.isNotEmpty()) {
            val today = r7.split(",").lastOrNull()?.trim()?.toIntOrNull() ?: 0
            val goal = p.getInt("goal", 30)
            val rd = "今日閱讀 $today 分" + if (goal > 0) (if (today >= goal) " ✓" else " / $goal") else ""
            paint.textSize = 52f
            paint.color = if (goal > 0 && today >= goal && isColor) accent else Color.BLACK
            cv.drawText(rd, W - x - paint.measureText(rd), barTop + 100f, paint)
        }

        paint.typeface = regular
        paint.textSize = 42f
        paint.color = Color.BLACK
        var msg = p.getString("message", "").orEmpty()
        val (bat, batCap, batCharging) = resolveBattery(context, p)
        if (batCap < 20 && !batCharging) {
            msg = "電量 $batCap%，請充電"
        }
        val lunarText = formatLunar(now)
        val left = if (msg.isNotEmpty()) msg else if (lunarText.isNotEmpty()) "農曆$lunarText" else ""
        if (msg.isNotEmpty()) {
            paint.color = accent
            paint.typeface = bold
        }
        cv.drawText(left, x, barTop + 190f, paint)
        paint.color = Color.BLACK
        paint.typeface = regular
        if (bat.isNotEmpty()) cv.drawText(bat, W - x - paint.measureText(bat), barTop + 190f, paint)
    }

    fun hasCover(context: Context): Boolean = runCatching {
        pickCover(context).let { it.exists() && it.length() > 0L }
    }.getOrDefault(false)

    private fun fallbackWeather(context: Context): String = runCatching {
        val repo = WeatherRepository(context)
        val city = repo.city()
        val fc = repo.cached(city) ?: return@runCatching ""
        val kind = WeatherRules.kind(fc.code).label
        val cur = "${fc.temp.roundToInt()}°C "
        "${city.name} $cur$kind · ${fc.low.roundToInt()}–${fc.high.roundToInt()}°"
    }.getOrDefault("")

    private fun fallbackHoliday(context: Context): String = runCatching {
        val today = LocalDate.now()
        val repo = RocCalendarRepository(context)
        val schedules = buildMap<Int, RocYearSchedule> {
            repo.cached(today.year)?.let { put(today.year, it) }
            if (today.monthValue >= 10) {
                repo.cached(today.year + 1)?.let { put(today.year + 1, it) }
            }
        }
        if (schedules.isEmpty()) return@runCatching ""
        RocCalendarRules.formatCompactStatus(schedules, today)
    }.getOrDefault("")

    private fun resolveBattery(context: Context, p: SharedPreferences): Triple<String, Int, Boolean> {
        val raw = p.getString("battery", "").orEmpty()
        if (raw.isNotEmpty()) {
            return Triple(raw, p.getInt("cap", 100), !raw.contains("未充電"))
        }
        val b = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return Triple("", 100, true)
        val level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return Triple("", 100, true)
        val pct = (level * 100) / scale
        val plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val label = if (plugged) "充電中 $pct%" else "電量 $pct%"
        return Triple(label, pct, plugged)
    }

    fun pickCover(context: Context): File {
        val dir = context.filesDir
        val hy = File(dir, "cover.jpg")
        val hyTime = if (hy.length() > 0L) hy.lastModified() else 0L
        val dbFile = File(dir, "momo.db")
        if (!dbFile.exists()) return hy
        return runCatching {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT coverPath, cover, lastReadTime FROM Book WHERE lastReadTime > 0 ORDER BY lastReadTime DESC LIMIT 1", null).use { q ->
                    if (!q.moveToFirst()) {
                        hy
                    } else {
                        var path = if (q.getType(0) == android.database.Cursor.FIELD_TYPE_STRING) q.getString(0) else null
                        if (path.isNullOrEmpty() && q.getType(1) == android.database.Cursor.FIELD_TYPE_STRING) {
                            path = q.getString(1)
                        }
                        var t = if (q.getType(2) == android.database.Cursor.FIELD_TYPE_INTEGER) q.getLong(2) else 0L
                        if (t in 1L..99_999_999_999L) t *= 1000L
                        if (!path.isNullOrEmpty()) {
                            val pathDst = File(dir, "momo_cover_path")
                            val pathTmp = File.createTempFile("momo_path_", ".tmp", dir)
                            try {
                                FileOutputStream(pathTmp).use { it.write(path.toByteArray(Charsets.UTF_8)) }
                                if (!pathTmp.renameTo(pathDst)) {
                                    pathTmp.copyTo(pathDst, overwrite = true)
                                    pathTmp.delete()
                                }
                            } catch (e: Exception) {
                                pathTmp.delete()
                            }
                        }
                        val momoCover = File(dir, "cover_momo.jpg")
                        if (t > hyTime && momoCover.length() > 0L) momoCover else hy
                    }
                }
            }
        }.getOrDefault(hy)
    }

    private fun saveBitmap(context: Context, b: Bitmap): File {
        val dst = File(context.filesDir, "standby_dash.png")
        val tmp = File.createTempFile("standby_dash_", ".tmp", context.filesDir)
        try {
            FileOutputStream(tmp).use { out ->
                if (!b.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw java.io.IOException("Failed to encode standby PNG")
                }
            }
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            dst.setReadable(true, false)
            return dst
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    private fun drawReadingChart(
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        r7: String,
        streak: Int,
        goal: Int,
        y: Float,
        h: Float,
        accent: Int,
        isColor: Boolean
    ): Float {
        val x = 80f
        val mins = r7.split(",").map { it.trim().toIntOrNull() ?: 0 }
        if (mins.isEmpty()) return y
        val maxVal = maxOf(30, goal, mins.maxOrNull() ?: 30)
        val week = mins.sum()
        val today = mins.last()

        val barPaint = Paint().apply { color = accent }
        cv.drawRect(x, y - 62f, x + 16f, y + 4f, barPaint)
        paint.color = Color.BLACK
        paint.typeface = bold
        paint.textSize = 64f
        val head = "今日閱讀 ${formatMinutes(today)}"
        cv.drawText(head, x + 40f, y, paint)
        val headW = paint.measureText(head)
        if (goal > 0) {
            paint.typeface = regular
            paint.textSize = 40f
            val gText = if (today >= goal) "達成 $goal 分目標" else "目標 $goal 分"
            cv.drawText(gText, x + 40f + headW + 24f, y - 4f, paint)
        }
        paint.typeface = regular
        paint.textSize = 44f
        val sub = "近 7 天 ${formatMinutes(week)}" + if (streak > 1) "　連續 $streak 天" else ""
        cv.drawText(sub, W - x - paint.measureText(sub), y, paint)

        val top = y + 70f
        val bw = (W - 2f * x) / mins.size.toFloat()
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -(mins.size - 1)) }
        // Monochrome uses pure black outline for past days to avoid E-Ink dithering blur; Color uses solid dark fill.
        val pastBarPaint = Paint().apply {
            if (isColor) {
                color = Color.rgb(90, 90, 90)
                style = Paint.Style.FILL
            } else {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
        }

        if (goal > 0) {
            val dashPaint = Paint().apply {
                color = Color.BLACK
                strokeWidth = 3f
                pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
            }
            val gy = top + h - h * goal / maxVal
            cv.drawLine(x, gy, W - x, gy, dashPaint)
        }

        for (i in mins.indices) {
            val bh = if (mins[i] == 0) 4f else maxOf(10f, h * mins[i] / maxVal)
            val l = x + i * bw + bw * 0.18f
            val r = x + (i + 1) * bw - bw * 0.18f
            val usePaint = if (i == mins.lastIndex) barPaint else pastBarPaint
            cv.drawRect(l, top + h - bh, r, top + h, usePaint)

            paint.textSize = 36f
            paint.color = Color.BLACK
            val lab = "週${WEEK[cal.get(Calendar.DAY_OF_WEEK) - 1]}"
            cv.drawText(lab, (l + r) / 2f - paint.measureText(lab) / 2f, top + h + 46f, paint)
            if (mins[i] > 0) {
                val v = mins[i].toString()
                cv.drawText(v, (l + r) / 2f - paint.measureText(v) / 2f, top + h - bh - 10f, paint)
            }
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        paint.color = Color.BLACK
        return top + h + 60f
    }

    private fun formatMinutes(min: Int): String =
        if (min < 60) "$min 分" else "${min / 60} 小時" + if (min % 60 > 0) " ${min % 60} 分" else ""

    private fun drawCell(cv: Canvas, paint: Paint, regular: Typeface, bold: Typeface, raw: String, x: Float, y: Float, accent: Int, isColor: Boolean) {
        val alert = raw.startsWith("!")
        val s = if (alert) raw.substring(1) else raw
        val sp = s.indexOf(' ')
        val lab = if (sp > 0) s.substring(0, sp) else ""
        val value = if (sp > 0) s.substring(sp + 1) else s
        paint.typeface = regular
        paint.textSize = 46f
        paint.color = Color.BLACK
        cv.drawText(lab, x, y, paint)
        val w = paint.measureText(lab) + 22f
        paint.typeface = bold
        paint.textSize = 62f
        paint.color = if (alert) accent else Color.BLACK
        val displayVal = if (alert && !isColor) "⚠ $value" else value
        cv.drawText(displayVal, x + w, y, paint)
        if (alert) {
            val u = Paint().apply { color = accent }
            cv.drawRect(x + w, y + 12f, x + w + paint.measureText(displayVal), y + 20f, u)
        }
        paint.color = Color.BLACK
    }

    private fun drawDivider(cv: Canvas, y: Float) {
        val l = Paint().apply {
            color = Color.BLACK
            strokeWidth = 5f
        }
        cv.drawLine(80f, y, W - 80f, y, l)
    }

    fun formatLunar(now: Calendar): String = runCatching {
        val cc = ChineseCalendar(now.time)
        val m = cc.get(ChineseCalendar.MONTH) + 1
        val d = cc.get(ChineseCalendar.DAY_OF_MONTH)
        val leap = cc.get(ChineseCalendar.IS_LEAP_MONTH) == 1
        val month = (if (leap) "閏" else "") + (if (m == 1) "正" else NUM[m]) + "月"
        val day = when {
            d <= 10 -> "初${NUM[d]}"
            d < 20 -> "十${NUM[d - 10]}"
            d == 20 -> "二十"
            d < 30 -> "廿${NUM[d - 20]}"
            else -> "三十"
        }
        month + day
    }.getOrDefault("")
}
