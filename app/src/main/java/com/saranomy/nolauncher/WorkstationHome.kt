// molauncher contributors: added Theme 4 two-column Reading Workstation home layout, 2026-12-25. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WsInk = Color.Black
private val WsSubInk = Color(0xFF1A1A1A)
private val WsRule = Color(0xFF222222)
private val WsGrayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WorkstationHome(
    now: ZonedDateTime,
    lunarText: String,
    tzChip: String,
    rocStatus: String,
    batteryPct: Int,
    batteryCharging: Boolean,
    wifiConnected: Boolean,
    weatherCoordinator: WeatherCoordinator,
    weatherRepository: WeatherRepository,
    widgetContent: (@Composable () -> Unit)?,
    widgetLabel: String?,
    memos: List<MemoItem>,
    recentBooks: List<RecentBookUi>,
    favoriteApps: List<DeskApp>,
    grayscaleIcons: Boolean,
    onOpenDateSettings: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onFullRefresh: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenAllApps: () -> Unit,
    onPickWidget: () -> Unit,
    onRemoveWidget: () -> Unit,
    onAddMemo: (String) -> Unit,
    onToggleMemo: (String) -> Unit,
    onDeleteMemo: (String) -> Unit,
    onRefreshBooks: () -> Unit,
    onOpenBookApp: (String) -> Unit,
    onMediaPrev: () -> Unit,
    onMediaPlayPause: () -> Unit,
    onMediaNext: () -> Unit,
    onQuickVolume: () -> Unit,
    onQuickFrontlight: () -> Unit,
    onQuickWifi: () -> Unit,
    onQuickBluetooth: () -> Unit,
    onQuickSettings: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onEditFavorites: () -> Unit
) {
    var showAddMemo by remember { mutableStateOf(false) }
    var memoDraft by remember { mutableStateOf("") }

    Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val bat = if (batteryPct >= 0) "${if (batteryCharging) "充電中 " else "電量 "}$batteryPct%" else ""
                val net = if (wifiConnected) "" else "無 Wi-Fi"
                Text(
                    listOf(bat, net).filter { it.isNotEmpty() }.joinToString(" · "),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = WsInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                WsTopAction("主題", onOpenThemeSettings)
                WsVertPipe()
                WsTopAction("全刷", onFullRefresh)
                WsVertPipe()
                WsTopAction("重整", onRefreshAll)
                WsVertPipe()
                WsTopAction("全部", onOpenAllApps)
            }
            HorizontalDivider(thickness = 1.5.dp, color = WsInk)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Spacer(Modifier.height(2.dp))

                // Row 1: Two-column Date + Weather Hero
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpenDateSettings
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "$tzChip ▾",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WsSubInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (rocStatus.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .border(1.2.dp, WsInk, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        rocStatus,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WsInk,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        val weekZh = when (now.dayOfWeek) {
                            DayOfWeek.MONDAY -> "週一"
                            DayOfWeek.TUESDAY -> "週二"
                            DayOfWeek.WEDNESDAY -> "週三"
                            DayOfWeek.THURSDAY -> "週四"
                            DayOfWeek.FRIDAY -> "週五"
                            DayOfWeek.SATURDAY -> "週六"
                            DayOfWeek.SUNDAY -> "週日"
                            else -> ""
                        }
                        Text(
                            "${now.monthValue}月${now.dayOfMonth}日 $weekZh",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = WsInk,
                            maxLines = 1
                        )
                        val hhmm = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
                        Text(
                            listOf(hhmm, lunarText).filter { it.isNotEmpty() }.joinToString(" · "),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = WsSubInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(Modifier.width(1.dp).height(76.dp).background(Color(0xFFCCCCCC)))

                    Box(modifier = Modifier.weight(0.95f)) {
                        WeatherPanel(now, weatherCoordinator, weatherRepository)
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = WsRule)

                // Row 2: Two-column Widget/Calendar (Left) + Memo & Continue Reading (Right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Left column: AppWidget or fallback Mini Month Calendar
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                widgetLabel ?: "日曆 · 本月",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = WsInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "更換",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = WsInk,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onPickWidget
                                    )
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                            if (widgetContent != null) {
                                Text(" | ", fontSize = 13.5.sp, color = WsInk)
                                Text(
                                    "移除",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WsInk,
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onRemoveWidget
                                        )
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        if (widgetContent != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(178.dp)
                                    .border(1.dp, WsInk, RoundedCornerShape(6.dp))
                                    .clip(RoundedCornerShape(6.dp))
                                    .padding(2.dp)
                            ) {
                                widgetContent()
                            }
                        } else {
                            WsMiniMonthCalendar(now = now)
                        }
                    }

                    // Right column: Memo + Continue Reading
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Memo block
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Memo", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = WsInk, modifier = Modifier.weight(1f))
                                Text(
                                    "+新增",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WsInk,
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showAddMemo = true }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = WsInk)
                            Spacer(Modifier.height(4.dp))
                            if (memos.isEmpty()) {
                                Text(
                                    "點右上新增記事（長按可刪除）",
                                    fontSize = 13.5.sp,
                                    color = WsSubInk,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showAddMemo = true }
                                        .padding(vertical = 4.dp)
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    memos.take(4).forEach { m ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = { onToggleMemo(m.id) },
                                                    onLongClick = { onDeleteMemo(m.id) }
                                                )
                                                .padding(vertical = 1.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                if (m.done) "☑" else "☐",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = WsInk
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                m.text,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = WsInk,
                                                textDecoration = if (m.done) TextDecoration.LineThrough else TextDecoration.None,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Continue Reading block (3 covers)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("繼續閱讀", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = WsInk, modifier = Modifier.weight(1f))
                                Text(
                                    "↻",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WsInk,
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onRefreshBooks
                                        )
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = WsInk)
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (i in 0 until 3) {
                                    val book = recentBooks.getOrNull(i)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(0.72f)
                                            .border(1.2.dp, WsInk, RoundedCornerShape(4.dp))
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable(
                                                enabled = book != null,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                if (book != null) onOpenBookApp(book.packageName)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val bmp = book?.coverBitmap
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = book.title,
                                                contentScale = ContentScale.Crop,
                                                colorFilter = if (grayscaleIcons) WsGrayscale else null,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else if (book != null) {
                                            Text(
                                                book.title,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = WsInk,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(4.dp)
                                            )
                                        } else {
                                            Text("—", fontSize = 14.sp, color = WsSubInk)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = WsRule)

                // Row 3: Music controls (Left) + System Quick Toggles (Right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("音樂", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = WsInk)
                        HorizontalDivider(thickness = 1.dp, color = WsInk)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WsMediaButton(Icons.Outlined.SkipPrevious, "上一首", onMediaPrev)
                            WsMediaButton(Icons.Outlined.PlayArrow, "播放 / 暫停", onMediaPlayPause)
                            WsMediaButton(Icons.Outlined.SkipNext, "下一首", onMediaNext)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "音訊媒體控制（支援系統播放器）",
                            fontSize = 13.5.sp,
                            color = WsSubInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text("快捷", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = WsInk)
                        HorizontalDivider(thickness = 1.dp, color = WsInk)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            WsQuickSquare(Icons.Outlined.VolumeUp, "音量", Modifier.weight(1f), onQuickVolume)
                            WsQuickSquare(Icons.Outlined.LightMode, "冷光", Modifier.weight(1f), onQuickFrontlight)
                            WsQuickSquare(Icons.Outlined.Wifi, "Wi-Fi", Modifier.weight(1f), onQuickWifi)
                            WsQuickSquare(Icons.Outlined.Bluetooth, "藍牙", Modifier.weight(1f), onQuickBluetooth)
                            WsQuickSquare(Icons.Outlined.Settings, "設定", Modifier.weight(1f), onQuickSettings)
                        }
                    }
                }

                HorizontalDivider(thickness = 1.5.dp, color = WsInk)

                // Bottom: 4x3 App Grid (up to 12 favorites)
                val gridApps = favoriteApps.take(12)
                if (gridApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.2.dp, WsInk, RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onEditFavorites
                            )
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("點此選擇常用 App（最多 12 個）", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = WsInk)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gridApps.chunked(4).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (i in 0 until 4) {
                                    val app = row.getOrNull(i)
                                    if (app == null) {
                                        Spacer(Modifier.weight(1f))
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .combinedClickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = { onLaunchApp(app.packageName) },
                                                    onLongClick = onEditFavorites
                                                )
                                                .padding(vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Image(
                                                bitmap = app.icon.asImageBitmap(),
                                                contentDescription = app.label,
                                                colorFilter = if (grayscaleIcons) WsGrayscale else null,
                                                modifier = Modifier.size(44.dp)
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            AutoFitSingleLineText(
                                                text = app.label,
                                                color = WsInk,
                                                baseFontSize = 14.5.sp,
                                                minFontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center,
                                                layoutKey = app.packageName
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "編輯（長按圖示亦可）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = WsInk,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onEditFavorites
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }

    if (showAddMemo) {
        EInkDialogFrame(
            onDismissRequest = { showAddMemo = false },
            title = { Text("新增 Memo 記事", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            actions = {
                TextButton(onClick = { showAddMemo = false }) {
                    Text("取消", fontSize = 15.sp, color = Color.Black)
                }
                TextButton(onClick = {
                    val trimmed = memoDraft.trim()
                    if (trimmed.isNotEmpty()) {
                        onAddMemo(trimmed)
                        memoDraft = ""
                    }
                    showAddMemo = false
                }) {
                    Text("加入", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        ) {
            OutlinedTextField(
                value = memoDraft,
                onValueChange = { memoDraft = it },
                singleLine = true,
                placeholder = { Text("輸入備忘事項…", fontSize = 14.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Black,
                    unfocusedBorderColor = Color.Black,
                    focusedTextColor = Color.Black,
                    unfocusedTextColor = Color.Black
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WsMiniMonthCalendar(now: ZonedDateTime) {
    val today = now.toLocalDate()
    val ym = YearMonth.from(today)
    val firstDow = ym.atDay(1).dayOfWeek.value % 7 // Sun=0..Sat=6
    val daysInMonth = ym.lengthOfMonth()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, WsInk, RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text("${ym.monthValue}月", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = WsInk)
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("日", "一", "二", "三", "四", "五", "六").forEach { d ->
                Text(
                    d,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = WsInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        HorizontalDivider(thickness = 0.8.dp, color = WsInk)
        val totalCells = ((firstDow + daysInMonth + 6) / 7) * 7
        for (rowStart in 0 until totalCells step 7) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (offset in 0 until 7) {
                    val dayNum = rowStart + offset - firstDow + 1
                    val valid = dayNum in 1..daysInMonth
                    val isToday = valid && dayNum == today.dayOfMonth
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(if (isToday) WsInk else Color.Transparent, RoundedCornerShape(4.dp))
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (valid) dayNum.toString() else "",
                            fontSize = 13.5.sp,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (isToday) Color.White else WsInk
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WsMediaButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .border(1.2.dp, WsInk, RoundedCornerShape(6.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = WsInk, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun WsQuickSquare(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .border(1.2.dp, WsInk, RoundedCornerShape(6.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = WsInk, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        AutoFitSingleLineText(
            text = label,
            color = WsInk,
            baseFontSize = 13.5.sp,
            minFontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            layoutKey = label
        )
    }
}

@Composable
private fun WsTopAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = WsInk,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun WsVertPipe() {
    Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(14.dp).background(WsRule))
}
