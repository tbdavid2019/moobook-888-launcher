// molauncher contributors: added Theme 5 categorized Bookshelf & Wallpaper home layout, 2026-12-25. SPDX-License-Identifier: AGPL-3.0-or-later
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
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val BsInk = Color.Black
private val BsSubInk = Color(0xFF1A1A1A)
private val BsGrayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookshelfWallpaperHome(
    now: ZonedDateTime,
    rocStatus: String,
    batteryPct: Int,
    batteryCharging: Boolean,
    weatherCoordinator: WeatherCoordinator,
    weatherRepository: WeatherRepository,
    readingApps: List<DeskApp>,
    toolApps: List<DeskApp>,
    recentApps: List<DeskApp>,
    wallpaperBitmap: ImageBitmap?,
    wallpaperEnabled: Boolean,
    isColorPanel: Boolean,
    grayscaleIcons: Boolean,
    onOpenDateSettings: () -> Unit,
    onToggleDisplayMode: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenAllApps: () -> Unit,
    onCleanMemory: () -> Unit,
    onPowerSleep: () -> Unit,
    onLaunchApp: (String) -> Unit
) {
    Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (wallpaperEnabled && wallpaperBitmap != null) {
                Image(
                    bitmap = wallpaperBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = if (!isColorPanel) BsGrayscale else null,
                    modifier = Modifier.fillMaxSize()
                )
                // Soft white veil preserves crisp black text & icons on E-Ink
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.78f))
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero: Big Clock + Holiday Pill + Date (Left) | Battery + Weather (Right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpenDateSettings
                            )
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)),
                                fontSize = 46.sp,
                                fontWeight = FontWeight.Bold,
                                color = BsInk,
                                maxLines = 1
                            )
                            if (rocStatus.isNotEmpty()) {
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                                        .border(1.4.dp, BsInk, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        rocStatus,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BsInk,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        val weekZh = when (now.dayOfWeek) {
                            DayOfWeek.MONDAY -> "星期一"
                            DayOfWeek.TUESDAY -> "星期二"
                            DayOfWeek.WEDNESDAY -> "星期三"
                            DayOfWeek.THURSDAY -> "星期四"
                            DayOfWeek.FRIDAY -> "星期五"
                            DayOfWeek.SATURDAY -> "星期六"
                            DayOfWeek.SUNDAY -> "星期日"
                            else -> ""
                        }
                        Text(
                            "${now.year}年${now.monthValue}月${now.dayOfMonth}日 $weekZh",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BsInk,
                            maxLines = 1
                        )
                    }

                    Column(
                        modifier = Modifier.weight(0.9f),
                        horizontalAlignment = Alignment.End
                    ) {
                        if (batteryPct >= 0) {
                            Text(
                                text = if (batteryCharging) "充電 $batteryPct%" else "$batteryPct%",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = BsInk
                            )
                        }
                        WeatherPanel(now, weatherCoordinator, weatherRepository)
                    }
                }

                // 5 Quick Action Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BsPillButton(
                        icon = Icons.Outlined.Contrast,
                        label = if (isColorPanel) "彩色" else "刷新",
                        modifier = Modifier.weight(1f),
                        onClick = onToggleDisplayMode
                    )
                    BsPillButton(
                        icon = Icons.Outlined.SwapHoriz,
                        label = "切換",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenThemeSettings
                    )
                    BsPillButton(
                        icon = Icons.Outlined.Apps,
                        label = "書櫃",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenAllApps
                    )
                    BsPillButton(
                        icon = Icons.Outlined.CleaningServices,
                        label = "清理",
                        modifier = Modifier.weight(1f),
                        onClick = onCleanMemory
                    )
                    BsPillButton(
                        icon = Icons.Outlined.PowerSettingsNew,
                        label = "電源",
                        modifier = Modifier.weight(1f),
                        onClick = onPowerSleep
                    )
                }

                // Category 1: Reading Library (3-col grid)
                BsAppSection(
                    title = "閱讀書庫",
                    apps = readingApps,
                    columns = 3,
                    grayscaleIcons = grayscaleIcons,
                    emptyHint = "尚未安裝閱讀軟體，點此開啟全部 App",
                    onEmptyClick = onOpenAllApps,
                    onAppClick = onLaunchApp,
                    onAppLongClick = onOpenThemeSettings
                )

                // Category 2: Settings & Tools (3-col grid)
                BsAppSection(
                    title = "設定與工具",
                    apps = toolApps,
                    columns = 3,
                    grayscaleIcons = grayscaleIcons,
                    emptyHint = "開啟全部應用程式",
                    onEmptyClick = onOpenAllApps,
                    onAppClick = onLaunchApp,
                    onAppLongClick = onOpenThemeSettings
                )

                // Category 3: Recently Used (4-col row)
                BsAppSection(
                    title = "最近使用",
                    apps = recentApps,
                    columns = 4,
                    grayscaleIcons = grayscaleIcons,
                    emptyHint = "開啟任何 App 後會顯示於此",
                    onEmptyClick = onOpenAllApps,
                    onAppClick = onLaunchApp,
                    onAppLongClick = onOpenThemeSettings
                )
            }
        }
    }
}

@Composable
private fun BsPillButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.88f), RoundedCornerShape(999.dp))
            .border(1.4.dp, BsInk, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = BsInk, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        AutoFitSingleLineText(
            text = label,
            color = BsInk,
            baseFontSize = 14.sp,
            minFontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            layoutKey = label
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BsAppSection(
    title: String,
    apps: List<DeskApp>,
    columns: Int,
    grayscaleIcons: Boolean,
    emptyHint: String,
    onEmptyClick: () -> Unit,
    onAppClick: (String) -> Unit,
    onAppLongClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = BsInk
        )
        if (apps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.82f), RoundedCornerShape(8.dp))
                    .border(1.2.dp, BsInk, RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onEmptyClick
                    )
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(emptyHint, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = BsSubInk)
            }
        } else {
            apps.chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (i in 0 until columns) {
                        val app = row.getOrNull(i)
                        if (app == null) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val iconSize = if (columns >= 4) 48.dp else 56.dp
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { onAppClick(app.packageName) },
                                        onLongClick = onAppLongClick
                                    )
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    bitmap = app.icon.asImageBitmap(),
                                    contentDescription = app.label,
                                    colorFilter = if (grayscaleIcons) BsGrayscale else null,
                                    modifier = Modifier
                                        .size(iconSize)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.height(6.dp))
                                AutoFitSingleLineText(
                                    text = app.label,
                                    color = BsInk,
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
}
