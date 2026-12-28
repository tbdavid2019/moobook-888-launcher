// molauncher contributors: added dynamic standby dashboard, book-cover, letterpress excerpt/focus/deck/calibration cards & barcode footer, 2026-12-25. SPDX-License-Identifier: Apache-2.0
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
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.icu.util.ChineseCalendar
import android.os.BatteryManager
import android.os.Build
import android.view.WindowManager
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

data class ReadingExcerptData(
    val quote: String,
    val note: String = "",
    val bookTitle: String = "",
    val author: String = "",
    val chapter: String = ""
)

object KoreaderHighlightParser {
    private val FIELD_TEXT = Regex("""\["text"\]\s*=\s*"((?:[^"\\]|\\.)*)"""")
    private val FIELD_NOTE = Regex("""\["note"\]\s*=\s*"((?:[^"\\]|\\.)*)"""")
    private val FIELD_CHAPTER = Regex("""\["chapter"\]\s*=\s*"((?:[^"\\]|\\.)*)"""")
    private val FIELD_DATETIME = Regex("""\["datetime"\]\s*=\s*"((?:[^"\\]|\\.)*)"""")
    private val FIELD_TITLE = Regex("""\["title"\]\s*=\s*"((?:[^"\\]|\\.)*)"""")
    private val FIELD_AUTHORS = Regex("""\["authors"\]\s*=\s*"((?:[^"\\]|\\.)*)"""")

    private fun unescapeLua(raw: String): String = raw
        .replace("\\n", "\n")
        .replace("\\r", "")
        .replace("\\t", " ")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
        .trim()

    fun parseLatestHighlight(luaContent: String, fallbackBookTitle: String = ""): ReadingExcerptData? {
        if (luaContent.isBlank()) return null
        val bookTitle = FIELD_TITLE.find(luaContent)?.groupValues?.getOrNull(1)?.let(::unescapeLua)
            .orEmpty().ifBlank { fallbackBookTitle.trim() }
        val authors = FIELD_AUTHORS.find(luaContent)?.groupValues?.getOrNull(1)?.let(::unescapeLua).orEmpty()

        val blocks = luaContent.split(Regex("""\[\s*\d+\s*\]\s*=\s*\{"""))
        var best: Pair<String, ReadingExcerptData>? = null
        for (idx in 1 until blocks.size) {
            val chunk = blocks[idx].substringBefore("\n    },")
            val text = FIELD_TEXT.find(chunk)?.groupValues?.getOrNull(1)?.let(::unescapeLua).orEmpty()
            if (text.isBlank()) continue
            val note = FIELD_NOTE.find(chunk)?.groupValues?.getOrNull(1)?.let(::unescapeLua).orEmpty()
            val chapter = FIELD_CHAPTER.find(chunk)?.groupValues?.getOrNull(1)?.let(::unescapeLua).orEmpty()
            val dt = FIELD_DATETIME.find(chunk)?.groupValues?.getOrNull(1)?.let(::unescapeLua).orEmpty()
            val candidate = ReadingExcerptData(
                quote = text,
                note = note,
                bookTitle = bookTitle,
                author = authors,
                chapter = chapter
            )
            if (best == null || dt >= best.first) {
                best = dt to candidate
            }
        }
        return best?.second
    }
}

/**
 * Renders an E-Ink standby PNG (`files/standby_dash.png`) for momoBOOK:
 * - Dashboard mode (`""` / `"dashboard"`): date, lunar calendar, ROC holiday countdown, weather, HA card, 7-day reading chart.
 * - Cover mode (`"cover"`): HyRead or momoBOOK Reader latest book cover (with Kaleido 3 R3 on Color or 16-gray dither on Mono) + bottom bar.
 * - Excerpt mode (`"excerpt"`): Letterpress quote/reading-excerpt card with optical golden-ratio margins & frame.
 * - Focus mode (`"focus"`): Analog desk focus card with today's intention & checkbox priorities.
 * - Deck mode (`"deck"`): Rotates through selected StandbyGallery Deck items.
 * - Calibration mode (`"calibration"`): 300dpi E-Ink typography, gray-ramp, dither & barcode calibration sheet.
 */
object ReadingStandbyRenderer {
    const val W = 1264
    const val H = 1680
    private val WEEK = arrayOf("日", "一", "二", "三", "四", "五", "六")
    private val NUM = arrayOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")

    fun previewFile(context: Context): File = File(context.filesDir, "standby_dash.png")

    fun resolvePanelResolution(context: Context): Pair<Int, Int> = runCatching {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@runCatching W to H
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            val pw = minOf(b.width(), b.height())
            val ph = maxOf(b.width(), b.height())
            if (pw >= 600 && ph >= 800) pw to ph else W to H
        } else {
            @Suppress("DEPRECATION")
            val dm = android.util.DisplayMetrics().also { wm.defaultDisplay?.getRealMetrics(it) }
            val pw = minOf(dm.widthPixels, dm.heightPixels)
            val ph = maxOf(dm.widthPixels, dm.heightPixels)
            if (pw >= 600 && ph >= 800) pw to ph else W to H
        }
    }.getOrDefault(W to H)

    fun render(context: Context, panelType: PanelType?): File {
        val isColor = panelType == PanelType.COLOR
        val accent = if (isColor) Color.rgb(200, 40, 40) else Color.BLACK
        val p = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        val (targetW, targetH) = resolvePanelResolution(context)
        val baseBmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        var coverBitmap: Bitmap? = null
        var processedCover: Bitmap? = null
        var finalOutBmp: Bitmap? = null
        try {
            val cv = Canvas(baseBmp)
            cv.drawColor(Color.WHITE)

            val themePrefs = runCatching { HomeThemePrefs(context) }.getOrNull()
            val fontChoice = themePrefs?.fontChoice ?: AppFontChoice.SYSTEM
            val customFontPath = themePrefs?.customFontPath
            val regular = resolveNativeAppTypeface(context, fontChoice, bold = false, customFontPath = customFontPath)
            val bold = resolveNativeAppTypeface(context, fontChoice, bold = true, customFontPath = customFontPath)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                typeface = regular
            }
            val now = Calendar.getInstance()
            val standbyStyle = p.getString("style", "").orEmpty()
            val alert = alertText(p.getString("title", "").orEmpty(), p.getString("body", "").orEmpty())

            when (standbyStyle) {
                "cover" -> {
                    val coverFile = pickCover(context)
                    coverBitmap = coverFile.takeIf { it.length() > 0L }?.let { decodeCoverBounded(it) }
                    if (coverBitmap != null) {
                        processedCover = if (isColor) {
                            EinkImageProcessor.applyKaleido3R3(coverBitmap)
                        } else {
                            EinkImageProcessor.applyMonoDither(coverBitmap, mode = MonoDitherMode.GRAYSCALE_16)
                        }
                        drawCoverPage(context, cv, paint, regular, bold, p, now, processedCover, accent, isColor)
                        if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
                        finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
                        return saveBitmap(context, finalOutBmp)
                    }
                }
                "deck" -> {
                    val repo = StandbyGalleryRepository(context, panelTypeProvider = { panelType })
                    val deckItem = repo.nextDeckItem()
                    if (deckItem != null) {
                        val deckFile = runCatching { repo.stageFileForItem(deckItem) }.getOrNull()
                        coverBitmap = deckFile?.takeIf { it.length() > 0L }?.let { decodeCoverBounded(it) }
                        if (coverBitmap != null) {
                            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            val sc = maxOf(W.toFloat() / coverBitmap.width, H.toFloat() / coverBitmap.height)
                            val dw = coverBitmap.width * sc
                            val dh = coverBitmap.height * sc
                            cv.drawBitmap(coverBitmap, null, RectF((W - dw) / 2f, (H - dh) / 2f, (W + dw) / 2f, (H + dh) / 2f), bmpPaint)
                            drawDeckOverlayFooter(context, cv, paint, regular, bold, p, now, deckItem.title)
                            if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
                            finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
                            return saveBitmap(context, finalOutBmp)
                        }
                    }
                }
                "excerpt" -> {
                    drawExcerptPage(context, cv, paint, regular, bold, p, now)
                    if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
                    finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
                    return saveBitmap(context, finalOutBmp)
                }
                "focus" -> {
                    drawFocusPage(context, cv, paint, regular, bold, p, now, accent)
                    if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
                    finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
                    return saveBitmap(context, finalOutBmp)
                }
                "audio" -> {
                    drawAudioPage(context, cv, paint, regular, bold, p, now, accent)
                    if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
                    finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
                    return saveBitmap(context, finalOutBmp)
                }
                "calibration" -> {
                    drawCalibrationPage(cv, paint, regular, bold, isColor)
                    finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
                    return saveBitmap(context, finalOutBmp)
                }
            }

            // Default: Dashboard mode (also fallback when cover/deck has no source)
            drawDashboardPage(context, cv, paint, regular, bold, p, now, accent, isColor)
            if (alert.isNotEmpty()) drawAlarmBanner(cv, paint, bold, alert, accent)
            finalOutBmp = scaleToPanelIfNeeded(baseBmp, targetW, targetH)
            return saveBitmap(context, finalOutBmp)
        } finally {
            if (finalOutBmp != null && finalOutBmp !== baseBmp && !finalOutBmp.isRecycled) {
                finalOutBmp.recycle()
            }
            if (processedCover != null && processedCover !== coverBitmap && !processedCover.isRecycled) {
                processedCover.recycle()
            }
            if (coverBitmap != null && !coverBitmap.isRecycled) {
                coverBitmap.recycle()
            }
            if (!baseBmp.isRecycled) {
                baseBmp.recycle()
            }
        }
    }

    private fun scaleToPanelIfNeeded(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        if (src.width == targetW && src.height == targetH) return src
        return Bitmap.createScaledBitmap(src, targetW, targetH, true)
    }

    private fun drawDashboardPage(
        context: Context,
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        p: SharedPreferences,
        now: Calendar,
        accent: Int,
        isColor: Boolean
    ) {
        val x = 80f
        paint.typeface = bold
        paint.color = Color.BLACK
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

        val wx = p.getString("weather", "").orEmpty().ifEmpty { fallbackWeather(context) }
        var y = 430f + shift
        if (wx.isNotEmpty()) {
            paint.textSize = 60f
            paint.typeface = bold
            cv.drawText(wx, x, y, paint)
            y += 40f
        }
        drawDivider(cv, y + 10f)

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

        val barcodeType = StandbyBarcodeType.resolve(p.getString("barcode_type", null))
        val barcodeVal = p.getString("barcode_value", "").orEmpty()
        val hasBarcode = barcodeType != StandbyBarcodeType.NONE && barcodeVal.isNotBlank()

        val r7 = p.getString("r7", "").orEmpty()
        if (r7.isNotEmpty()) {
            val chartTop = if (title.isEmpty()) y + 60f else y + 105f
            val chartH = when {
                title.isEmpty() -> if (shift > 0f || hasBarcode) 210f else 280f
                shift > 0f || hasBarcode -> 100f
                else -> 140f
            }
            drawReadingChart(cv, paint, regular, bold, r7, p.getInt("streak", 0), p.getInt("goal", 30), chartTop, chartH, accent, isColor)
        }

        if (hasBarcode) {
            drawOptionalFooterBarcode(cv, paint, bold, p, topY = H - 305f)
        }

        paint.typeface = regular
        paint.textSize = 44f
        paint.color = Color.BLACK
        var upd = String.format(Locale.ROOT, "待機畫面 %02d:%02d 更新", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
        val next = p.getString("next", "").orEmpty()
        if (next.isNotEmpty()) upd += "，下次 $next"
        drawDivider(cv, H - 150f)
        cv.drawText(upd, x, H - 80f, paint)
        if (batStr.isNotEmpty()) cv.drawText(batStr, W - x - paint.measureText(batStr), H - 80f, paint)
    }

    private fun drawExcerptPage(
        context: Context,
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        p: SharedPreferences,
        now: Calendar
    ) {
        val frameStyle = p.getString("excerpt_frame", "corners").orEmpty()
        drawLetterpressFrame(cv, frameStyle)

        val excerpt = resolveExcerpt(context, p)
        val x = 110f
        val maxW = W - 2 * x

        // Eyebrow header
        paint.typeface = bold
        paint.textSize = 36f
        paint.color = Color.rgb(40, 40, 40)
        val eyebrow = "EX LIBRIS · 活版書摘"
        cv.drawText(eyebrow, x, 130f, paint)
        val dateStr = String.format(Locale.ROOT, "%d.%02d.%02d 週%s", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH), WEEK[now.get(Calendar.DAY_OF_WEEK) - 1])
        cv.drawText(dateStr, W - x - paint.measureText(dateStr), 130f, paint)
        cv.drawLine(x, 152f, W - x, 152f, Paint().apply { color = Color.BLACK; strokeWidth = 3f })

        val barcodeType = StandbyBarcodeType.resolve(p.getString("barcode_type", null))
        val barcodeVal = p.getString("barcode_value", "").orEmpty()
        val hasBarcode = barcodeType != StandbyBarcodeType.NONE && barcodeVal.isNotBlank()
        val contentBottomLimit = if (hasBarcode) H - 360f else H - 260f

        // Measure quote & note lines to place at golden optical ratio (1 : 1.35)
        paint.typeface = bold
        paint.textSize = if (excerpt.quote.length <= 45) 68f else if (excerpt.quote.length <= 95) 56f else 48f
        val quoteLineH = paint.textSize * 1.48f
        val quoteLines = wrapText(excerpt.quote, paint, maxW).take(8)

        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 30, 30)
            typeface = regular
            textSize = 42f
        }
        val noteLines = if (excerpt.note.isNotBlank()) wrapText(excerpt.note, notePaint, maxW - 44f).take(4) else emptyList()
        val noteBlockH = if (noteLines.isNotEmpty()) 64f + noteLines.size * (notePaint.textSize * 1.42f) else 0f
        val totalContentH = 70f + quoteLines.size * quoteLineH + noteBlockH

        val availH = (contentBottomLimit - 210f).coerceAtLeast(300f)
        val topPad = ((availH - totalContentH) * (1f / 2.35f)).coerceAtLeast(40f)
        var y = 210f + topPad

        // Opening quotation glyph
        paint.typeface = bold
        paint.textSize = 96f
        paint.color = Color.rgb(90, 90, 90)
        cv.drawText("“", x - 12f, y, paint)
        y += 64f

        paint.color = Color.BLACK
        paint.textSize = if (excerpt.quote.length <= 45) 68f else if (excerpt.quote.length <= 95) 56f else 48f
        for (line in quoteLines) {
            cv.drawText(line, x, y, paint)
            y += quoteLineH
        }

        if (noteLines.isNotEmpty()) {
            y += 28f
            val barTop = y - 28f
            val barBottom = y + (noteLines.size - 1) * (notePaint.textSize * 1.42f) + 14f
            cv.drawRect(x, barTop, x + 8f, barBottom, Paint().apply { color = Color.BLACK })
            for (nl in noteLines) {
                cv.drawText(nl, x + 36f, y, notePaint)
                y += notePaint.textSize * 1.42f
            }
        }

        // Bottom book attribution
        val attrTop = if (hasBarcode) H - 320f else H - 200f
        cv.drawLine(x, attrTop - 36f, W - x, attrTop - 36f, Paint().apply { color = Color.BLACK; strokeWidth = 3f })
        paint.typeface = bold
        paint.textSize = 44f
        paint.color = Color.BLACK
        val bookLabel = if (excerpt.bookTitle.isNotBlank()) "《${excerpt.bookTitle}》" else "日常閱讀札記"
        cv.drawText(bookLabel, x, attrTop + 16f, paint)

        val metaParts = listOf(excerpt.author, excerpt.chapter).filter { it.isNotBlank() }.joinToString(" · ")
        if (metaParts.isNotBlank()) {
            paint.typeface = regular
            paint.textSize = 36f
            paint.color = Color.rgb(40, 40, 40)
            var m = metaParts
            while (paint.measureText(m) > maxW && m.length > 6) m = m.dropLast(2) + "…"
            cv.drawText(m, x, attrTop + 68f, paint)
        }

        if (hasBarcode) {
            drawOptionalFooterBarcode(cv, paint, bold, p, topY = H - 215f)
        }
    }

    private fun drawFocusPage(
        context: Context,
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        p: SharedPreferences,
        now: Calendar,
        accent: Int
    ) {
        drawLetterpressFrame(cv, "corners")
        val x = 96f
        val maxW = W - 2 * x

        // Large day & calendar header
        paint.typeface = bold
        paint.color = Color.BLACK
        paint.textSize = 210f
        val dayStr = String.format(Locale.ROOT, "%02d", now.get(Calendar.DAY_OF_MONTH))
        cv.drawText(dayStr, x, 260f, paint)

        val rightMetaX = x + paint.measureText(dayStr) + 40f
        paint.textSize = 44f
        val monthStr = "${now.get(Calendar.YEAR)} / ${now.get(Calendar.MONTH) + 1}月"
        cv.drawText(monthStr, rightMetaX, 130f, paint)
        paint.textSize = 62f
        val hol = p.getString("holiday", "").orEmpty().ifEmpty { fallbackHoliday(context) }
        val weekInfo = "星期${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]}"
        cv.drawText(weekInfo, rightMetaX, 206f, paint)
        if (hol.isNotEmpty()) {
            paint.typeface = regular
            paint.textSize = 38f
            cv.drawText(hol, rightMetaX, 258f, paint)
        }
        cv.drawLine(x, 300f, W - x, 300f, Paint().apply { color = Color.BLACK; strokeWidth = 6f })

        // Intention
        var y = 370f
        val intention = p.getString("focus_intention", "").orEmpty().ifBlank {
            p.getString("message", "").orEmpty().ifBlank { "Less, but better. 一次只做好重要的幾件事。" }
        }
        val pillPaint = Paint().apply { color = accent }
        cv.drawRect(x, y - 40f, x + 230f, y + 12f, pillPaint)
        paint.typeface = bold
        paint.textSize = 34f
        paint.color = Color.WHITE
        cv.drawText("TODAY FOCUS", x + 16f, y - 2f, paint)
        y += 66f
        paint.color = Color.BLACK
        paint.textSize = 52f
        for (line in wrapText("「$intention」", paint, maxW).take(2)) {
            cv.drawText(line, x, y, paint)
            y += 72f
        }

        // Priority checklist (reads focus_tasks or workstation memos)
        y += 28f
        cv.drawLine(x, y, W - x, y, Paint().apply { color = Color.BLACK; strokeWidth = 4f })
        y += 58f
        paint.typeface = bold
        paint.textSize = 38f
        cv.drawText("KEY PRIORITIES", x, y, paint)
        y += 28f

        val tasks = resolveFocusTasks(context, p)
        val boxStroke = Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 5f }
        val boxFill = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
        val sepPaint = Paint().apply { color = Color.rgb(175, 175, 175); strokeWidth = 2f }
        for ((idx, item) in tasks.take(6).withIndex()) {
            val (done, label) = item
            y += 78f
            val boxTop = y - 42f
            if (done) {
                cv.drawRect(x, boxTop, x + 44f, boxTop + 44f, boxFill)
                paint.color = Color.WHITE
                paint.typeface = bold
                paint.textSize = 34f
                cv.drawText("✓", x + 9f, y - 6f, paint)
            } else {
                cv.drawRect(x, boxTop, x + 44f, boxTop + 44f, boxStroke)
            }
            paint.color = if (done) Color.rgb(100, 100, 100) else Color.BLACK
            paint.typeface = if (done) regular else bold
            paint.textSize = 48f
            var txt = label
            while (paint.measureText(txt) > maxW - 76f && txt.length > 4) txt = txt.dropLast(2) + "…"
            cv.drawText(txt, x + 68f, y, paint)
            if (idx < tasks.take(6).lastIndex) {
                cv.drawLine(x, y + 32f, W - x, y + 32f, sepPaint)
            }
        }

        val barcodeType = StandbyBarcodeType.resolve(p.getString("barcode_type", null))
        val barcodeVal = p.getString("barcode_value", "").orEmpty()
        if (barcodeType != StandbyBarcodeType.NONE && barcodeVal.isNotBlank()) {
            drawOptionalFooterBarcode(cv, paint, bold, p, topY = H - 305f)
        }

        val (batStr, _, _) = resolveBattery(context, p)
        cv.drawLine(x, H - 150f, W - x, H - 150f, Paint().apply { color = Color.BLACK; strokeWidth = 4f })
        paint.typeface = regular
        paint.textSize = 40f
        paint.color = Color.BLACK
        cv.drawText("Less, but better.", x, H - 84f, paint)
        if (batStr.isNotEmpty()) cv.drawText(batStr, W - x - paint.measureText(batStr), H - 84f, paint)
    }

    private fun drawAudioPage(
        context: Context,
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        p: SharedPreferences,
        now: Calendar,
        accent: Int
    ) {
        val frameStyle = p.getString("excerpt_frame", "corners").orEmpty()
        drawLetterpressFrame(cv, frameStyle)
        val x = 96f
        val maxW = W - 2 * x

        val badgeText = "NOW LISTENING"
        paint.typeface = bold
        paint.textSize = 34f
        val badgeW = paint.measureText(badgeText) + 36f
        val badgePaint = Paint().apply { color = accent; style = Paint.Style.FILL }
        cv.drawRect(x, 128f, x + badgeW, 186f, badgePaint)
        paint.color = Color.WHITE
        cv.drawText(badgeText, x + 18f, 169f, paint)

        val audioManager = runCatching {
            context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        }.getOrNull()
        val isPlaying = runCatching { audioManager?.isMusicActive == true }.getOrDefault(false)
        val statusLabel = if (isPlaying) "音訊播放中" else "休眠聆聽卡"
        paint.color = Color.BLACK
        paint.typeface = regular
        paint.textSize = 38f
        cv.drawText(statusLabel, W - x - paint.measureText(statusLabel), 169f, paint)
        cv.drawLine(x, 224f, W - x, 224f, Paint().apply { color = Color.BLACK; strokeWidth = 5f })

        val channel = p.getString("audio_channel", "").orEmpty().trim()
            .ifBlank { if (isPlaying) "背景音訊／電台" else "Podcast 與有聲書" }
        val episode = p.getString("audio_title", "").orEmpty().trim()
            .ifBlank { if (isPlaying) "正在透過本機播放器收聽" else "透過區網印刷台可設定目前頻道與單集名稱" }

        // Minimalist vinyl / waveform emblem
        val cx = W / 2f
        val cy = 500f
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        cv.drawCircle(cx, cy, 130f, ringPaint)
        ringPaint.strokeWidth = 3f
        cv.drawCircle(cx, cy, 86f, ringPaint)
        cv.drawCircle(cx, cy, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })

        paint.color = Color.BLACK
        paint.typeface = bold
        paint.textSize = 44f
        var chLine = channel
        while (paint.measureText(chLine) > maxW && chLine.length > 4) chLine = chLine.dropLast(2) + "…"
        cv.drawText(chLine, (W - paint.measureText(chLine)) / 2f, 740f, paint)

        var y = 840f
        paint.textSize = 60f
        for (line in wrapText(episode, paint, maxW).take(4)) {
            cv.drawText(line, (W - paint.measureText(line)) / 2f, y, paint)
            y += 86f
        }

        val barcodeType = StandbyBarcodeType.resolve(p.getString("barcode_type", null))
        val barcodeVal = p.getString("barcode_value", "").orEmpty()
        if (barcodeType != StandbyBarcodeType.NONE && barcodeVal.isNotBlank()) {
            drawOptionalFooterBarcode(cv, paint, bold, p, topY = H - 305f)
        }

        val (batStr, _, _) = resolveBattery(context, p)
        cv.drawLine(x, H - 150f, W - x, H - 150f, Paint().apply { color = Color.BLACK; strokeWidth = 4f })
        paint.typeface = regular
        paint.textSize = 40f
        paint.color = Color.BLACK
        val dateStr = "${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日 週${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]}"
        cv.drawText(dateStr, x, H - 84f, paint)
        if (batStr.isNotEmpty()) cv.drawText(batStr, W - x - paint.measureText(batStr), H - 84f, paint)
    }

    private fun drawCalibrationPage(cv: Canvas, paint: Paint, regular: Typeface, bold: Typeface, isColor: Boolean) {
        drawLetterpressFrame(cv, "corners")
        val x = 84f
        val maxW = W - 2 * x
        paint.typeface = bold
        paint.color = Color.BLACK
        paint.textSize = 56f
        cv.drawText("E-INK CALIBRATION · 實機視覺校準卡", x, 130f, paint)
        paint.typeface = regular
        paint.textSize = 36f
        cv.drawText(if (isColor) "面板模式：Kaleido 3 彩色 (150ppi CFA / 300ppi Luma)" else "面板模式：黑白 16 階電子紙 (300ppi)", x, 184f, paint)
        cv.drawLine(x, 210f, W - x, 210f, Paint().apply { color = Color.BLACK; strokeWidth = 4f })

        // 1. Typography size & contrast ruler
        var y = 270f
        for (sz in listOf(24f, 28f, 34f, 42f, 52f)) {
            paint.typeface = bold
            paint.textSize = sz
            paint.color = Color.BLACK
            cv.drawText("${sz.roundToInt()}px 純黑繁中字級測試 E-Ink 012345", x, y, paint)
            y += sz + 22f
        }

        // 2. White-on-black bleed + mid-gray comparison
        y += 16f
        cv.drawRect(x, y, x + maxW / 2f - 16f, y + 90f, Paint().apply { color = Color.BLACK })
        paint.color = Color.WHITE
        paint.typeface = bold
        paint.textSize = 40f
        cv.drawText("黑底反白滲墨測試 ABC 123", x + 24f, y + 58f, paint)

        cv.drawRect(x + maxW / 2f + 16f, y, W - x, y + 90f, Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 4f })
        paint.color = Color.rgb(68, 68, 68)
        cv.drawText("#444444 網點比較", x + maxW / 2f + 38f, y + 58f, paint)
        y += 130f

        // 3. 16-level grayscale ramp + Atkinson 1-bit ramp
        paint.color = Color.BLACK
        paint.typeface = bold
        paint.textSize = 34f
        cv.drawText("16 階灰階漸層 vs Atkinson 1-bit 抖動對照：", x, y, paint)
        y += 22f
        val barW = maxW / 16f
        for (i in 0 until 16) {
            val g = ((15 - i) * 255f / 15f).roundToInt()
            cv.drawRect(x + i * barW, y, x + (i + 1) * barW, y + 80f, Paint().apply { color = Color.rgb(g, g, g) })
        }
        y += 96f
        val atkW = maxW.toInt()
        val atkH = 80
        val grad = IntArray(atkW * atkH) { idx ->
            val col = idx % atkW
            255 - ((col * 255) / (atkW - 1))
        }
        val dithered = EinkImageProcessor.atkinsonDitherPixels(grad, atkW, atkH, whiteClip = 256)
        val argb = IntArray(atkW * atkH) { -0x1000000 or (dithered[it] shl 16) or (dithered[it] shl 8) or dithered[it] }
        val strip = Bitmap.createBitmap(argb, atkW, atkH, Bitmap.Config.ARGB_8888)
        cv.drawBitmap(strip, x, y, Paint().apply { isAntiAlias = false; isFilterBitmap = false })
        strip.recycle()
        y += 120f

        // 4. Line weight ruler (1px .. 6px)
        paint.color = Color.BLACK
        cv.drawText("線寬測試 (1px – 6px)：", x, y, paint)
        y += 26f
        for (lw in 1..6) {
            paint.textSize = 28f
            cv.drawText("${lw}px", x, y + 10f, paint)
            cv.drawLine(x + 90f, y, W - x, y, Paint().apply { color = Color.BLACK; strokeWidth = lw.toFloat() })
            y += 34f
        }

        // 5. Pixel-aligned Barcode & QR scan test
        y += 24f
        EinkBarcodeEngine.draw1DBarcodeOnCanvas(
            cv,
            StandbyBarcodeType.TW_CARRIER,
            "/MOMO888",
            left = x,
            top = y,
            maxWidth = maxW * 0.58f,
            barHeightPx = 110f,
            labelTypeface = bold
        )
        EinkBarcodeEngine.drawQrOnCanvas(
            cv,
            "https://github.com/tbdavid2019/moobook-888-launcher",
            left = W - x - 210f,
            top = y - 10f,
            targetBoxPx = 210f
        )
    }

    private fun drawDeckOverlayFooter(
        context: Context,
        cv: Canvas,
        paint: Paint,
        regular: Typeface,
        bold: Typeface,
        p: SharedPreferences,
        now: Calendar,
        title: String
    ) {
        val barH = 110f
        cv.drawRect(0f, H - barH, W.toFloat(), H.toFloat(), Paint().apply { color = Color.WHITE })
        cv.drawLine(0f, H - barH, W.toFloat(), H - barH, Paint().apply { color = Color.BLACK; strokeWidth = 4f })
        paint.color = Color.BLACK
        paint.typeface = bold
        paint.textSize = 42f
        val left = "${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日 週${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]} · $title"
        cv.drawText(left, 60f, H - 40f, paint)
        val (batStr, _, _) = resolveBattery(context, p)
        if (batStr.isNotEmpty()) {
            paint.typeface = regular
            cv.drawText(batStr, W - 60f - paint.measureText(batStr), H - 40f, paint)
        }
    }

    private fun drawOptionalFooterBarcode(
        cv: Canvas,
        paint: Paint,
        bold: Typeface,
        p: SharedPreferences,
        topY: Float
    ) {
        val type = StandbyBarcodeType.resolve(p.getString("barcode_type", null))
        val value = p.getString("barcode_value", "").orEmpty()
        if (type == StandbyBarcodeType.NONE || value.isBlank()) return
        val x = 80f
        val maxW = W - 2 * x
        when (type) {
            StandbyBarcodeType.TW_CARRIER, StandbyBarcodeType.CODE128 -> {
                EinkBarcodeEngine.draw1DBarcodeOnCanvas(
                    canvas = cv,
                    type = type,
                    rawValue = value,
                    left = x,
                    top = topY,
                    maxWidth = maxW,
                    barHeightPx = 100f,
                    labelTypeface = bold
                )
            }
            StandbyBarcodeType.QR_CODE -> {
                val boxPx = 150f
                val qrRight = EinkBarcodeEngine.drawQrOnCanvas(cv, value, W - x - boxPx, topY - 12f, boxPx)
                if (qrRight > topY - 12f) {
                    paint.color = Color.BLACK
                    paint.typeface = bold
                    paint.textSize = 32f
                    cv.drawText("掃碼檢視", x, topY + 60f, paint)
                }
            }
            StandbyBarcodeType.NONE -> Unit
        }
    }

    private fun drawLetterpressFrame(cv: Canvas, frameStyle: String) {
        val framePaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val subPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        when (frameStyle) {
            "double" -> {
                cv.drawRect(36f, 36f, W - 36f, H - 36f, framePaint)
                cv.drawRect(52f, 52f, W - 52f, H - 52f, subPaint)
            }
            "notched" -> {
                val inset = 48f
                val notch = 28f
                cv.drawRect(inset, inset, W - inset, H - inset, framePaint)
                val clear = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
                val m = notch + 4f
                cv.drawRect(inset - 4f, inset - 4f, inset + m, inset + m, clear)
                cv.drawRect(W - inset - m, inset - 4f, W - inset + 4f, inset + m, clear)
                cv.drawRect(inset - 4f, H - inset - m, inset + m, H - inset + 4f, clear)
                cv.drawRect(W - inset - m, H - inset - m, W - inset + 4f, H - inset + 4f, clear)
                // Inner notches
                cv.drawLine(inset, inset + notch, inset + notch, inset + notch, framePaint)
                cv.drawLine(inset + notch, inset, inset + notch, inset + notch, framePaint)
                cv.drawLine(W - inset - notch, inset + notch, W - inset, inset + notch, framePaint)
                cv.drawLine(W - inset - notch, inset, W - inset - notch, inset + notch, framePaint)
                cv.drawLine(inset, H - inset - notch, inset + notch, H - inset - notch, framePaint)
                cv.drawLine(inset + notch, H - inset - notch, inset + notch, H - inset, framePaint)
                cv.drawLine(W - inset - notch, H - inset - notch, W - inset, H - inset - notch, framePaint)
                cv.drawLine(W - inset - notch, H - inset - notch, W - inset - notch, H - inset, framePaint)
            }
            else -> { // corners
                val inset = 42f
                val arm = 48f
                cv.drawLine(inset, inset, inset + arm, inset, framePaint)
                cv.drawLine(inset, inset, inset, inset + arm, framePaint)
                cv.drawLine(W - inset - arm, inset, W - inset, inset, framePaint)
                cv.drawLine(W - inset, inset, W - inset, inset + arm, framePaint)
                cv.drawLine(inset, H - inset, inset + arm, H - inset, framePaint)
                cv.drawLine(inset, H - inset - arm, inset, H - inset, framePaint)
                cv.drawLine(W - inset - arm, H - inset, W - inset, H - inset, framePaint)
                cv.drawLine(W - inset, H - inset - arm, W - inset, H - inset, framePaint)
            }
        }
    }

    private fun resolveExcerpt(context: Context, p: SharedPreferences): ReadingExcerptData {
        val customQuote = p.getString("excerpt_quote", "").orEmpty().trim()
        if (customQuote.isNotEmpty()) {
            return ReadingExcerptData(
                quote = customQuote,
                note = p.getString("excerpt_note", "").orEmpty().trim(),
                bookTitle = p.getString("excerpt_book", "").orEmpty().trim(),
                author = p.getString("excerpt_author", "").orEmpty().trim()
            )
        }
        val cachedLua = File(context.filesDir, "koreader_latest.lua")
        if (cachedLua.isFile && cachedLua.length() > 0L) {
            runCatching {
                KoreaderHighlightParser.parseLatestHighlight(cachedLua.readText())
            }.getOrNull()?.let { return it }
        }
        val dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return ReadingExcerptData(
            quote = DailyProphetRules.quoteFor(dayOfYear, 0).trim('「', '」'),
            note = "開著是閱讀，關著是生活。透過無線傳書網頁即可隨時替換這張書摘。",
            bookTitle = "momoBOOK 每日書摘"
        )
    }

    private fun resolveFocusTasks(context: Context, p: SharedPreferences): List<Pair<Boolean, String>> {
        val raw = p.getString("focus_tasks", "").orEmpty().trim()
        if (raw.isNotEmpty()) {
            return raw.lines().mapNotNull { line ->
                val t = line.trim()
                if (t.isEmpty()) null
                else if (t.startsWith("[x] ", ignoreCase = true) || t.startsWith("✓ ")) true to t.substring(if (t.startsWith("✓ ")) 2 else 4).trim()
                else if (t.startsWith("[ ] ")) false to t.substring(4).trim()
                else false to t
            }
        }
        val memos = WorkstationStore.loadMemos(context)
        if (memos.isNotEmpty()) {
            return memos.map { it.done to it.text }
        }
        return listOf(
            false to "完成今日閱讀目標",
            false to "整理筆記與書摘劃線",
            false to "透過區網傳書頁編輯這份待辦"
        )
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            if (paragraph.isBlank()) {
                out += ""
                continue
            }
            val current = StringBuilder()
            for (ch in paragraph) {
                val candidate = current.toString() + ch
                if (current.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                    out += current.toString()
                    current.clear()
                }
                current.append(ch)
            }
            if (current.isNotEmpty()) out += current.toString()
        }
        return out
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
