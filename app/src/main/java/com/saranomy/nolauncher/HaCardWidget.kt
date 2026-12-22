// molauncher contributors: added HA status card AppWidget + reading goal display (adapted from momobook-tune), 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.widget.RemoteViews

class HaCardWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (ACTION_HA_CARD == intent.action) {
            val edit = context.getSharedPreferences("hacard", Context.MODE_PRIVATE).edit()
            for (key in arrayOf("title", "body", "time", "weather", "battery", "holiday", "r7", "r30", "message", "next")) {
                if (intent.hasExtra(key)) {
                    edit.putString(key, intent.getStringExtra(key))
                }
            }
            if (intent.hasExtra("streak")) edit.putInt("streak", intent.getIntExtra("streak", 0))
            if (intent.hasExtra("cap")) edit.putInt("cap", intent.getIntExtra("cap", 100))
            edit.commit()

            if (intent.getBooleanExtra("standby", false)) {
                val panelType = DevicePanelPrefs(context).resolveActivePanel()
                runCatching { ReadingStandbyRenderer.render(context, panelType) }
            }
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, HaCardWidget::class.java))
            onUpdate(context, mgr, ids)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences("hacard", Context.MODE_PRIVATE)
        val isColor = DevicePanelPrefs(context).resolveActivePanel() == PanelType.COLOR
        val accent = if (isColor) Color.rgb(200, 40, 40) else Color.BLACK
        val views = RemoteViews(context.packageName, R.layout.ha_card_widget)

        val baseTitle = prefs.getString("title", "HA 狀態卡").orEmpty().ifEmpty { "HA 狀態卡" }
        val msg = prefs.getString("message", "").orEmpty()
        if (msg.isEmpty()) {
            views.setTextViewText(R.id.ha_title, baseTitle)
        } else {
            val titleSpan = SpannableStringBuilder("$baseTitle　")
            val start = titleSpan.length
            titleSpan.append("📌 ").append(msg)
            titleSpan.setSpan(ForegroundColorSpan(accent), start, titleSpan.length, 0)
            titleSpan.setSpan(StyleSpan(Typeface.BOLD), start, titleSpan.length, 0)
            titleSpan.setSpan(RelativeSizeSpan(0.85f), start, titleSpan.length, 0)
            views.setTextViewText(R.id.ha_title, titleSpan)
        }

        val left = SpannableStringBuilder()
        val right = SpannableStringBuilder()
        val bodyRaw = prefs.getString("body", "等待閱讀器回報或設定 HA 狀態卡").orEmpty()
        for (line in bodyRaw.split("|")) {
            val cols = line.split("　　", limit = 2)
            if (left.isNotEmpty()) {
                left.append('\n')
                right.append('\n')
            }
            appendEntry(left, cols.getOrNull(0)?.trim().orEmpty(), accent, isColor)
            appendEntry(right, cols.getOrNull(1)?.trim().orEmpty(), accent, isColor)
        }
        views.setTextViewText(R.id.ha_body_left, left)
        views.setTextViewText(R.id.ha_body_right, right)

        val time = prefs.getString("time", "").orEmpty()
        val r7 = prefs.getString("r7", "").orEmpty()
        if (r7.isEmpty()) {
            views.setTextViewText(R.id.ha_time, if (time.isEmpty()) "" else "更新 $time")
            views.setTextViewText(R.id.ha_reading, "")
        } else {
            val nums = r7.split(",").map { it.trim().toIntOrNull() ?: 0 }
            val today = nums.lastOrNull() ?: 0
            val week = nums.sum()
            val streak = prefs.getInt("streak", 0)
            val goal = prefs.getInt("goal", 30)
            val goalText = when {
                goal <= 0 -> ""
                today >= goal -> "（達成目標）"
                else -> " / 目標 $goal"
            }
            val streakText = if (streak > 1) "　連續 $streak 天" else ""
            views.setTextViewText(
                R.id.ha_reading,
                "今日閱讀 $today 分$goalText　近 7 天 $week 分$streakText"
            )
            val shortRead = "閱讀 $today${if (goal > 0) "/$goal" else ""} 分${if (goal > 0 && today >= goal) " ✓" else ""}"
            views.setTextViewText(R.id.ha_time, if (time.isEmpty()) shortRead else "$shortRead · $time")
        }

        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, views)
        }
    }

    companion object {
        const val ACTION_HA_CARD = "local.momobook.dashboard.HA_CARD"

        fun notifyAllWidgets(context: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, HaCardWidget::class.java))
                if (ids.isNotEmpty()) {
                    HaCardWidget().onUpdate(context, mgr, ids)
                }
            }
        }

        private fun appendEntry(b: SpannableStringBuilder, item: String, accent: Int, isColor: Boolean) {
            if (!item.startsWith("!")) {
                b.append(item)
                return
            }
            val start = b.length
            b.append(if (isColor) item.substring(1) else "[!] ${item.substring(1)}")
            b.setSpan(ForegroundColorSpan(accent), start, b.length, 0)
            b.setSpan(StyleSpan(Typeface.BOLD), start, b.length, 0)
        }
    }
}
