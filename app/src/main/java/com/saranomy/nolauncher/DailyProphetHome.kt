// molauncher contributors: added for 888theme Daily Prophet home layout, 2026-12-17. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.GregorianCalendar
import java.util.Locale

data class ProphetSlotUi(
    val token: String,
    val title: String,
    val subtitle: String,
    val iconKey: ProphetIconKey,
    val appIcon: ImageBitmap?
)

private val ProphetInk = Color.Black
private val ProphetSubInk = Color(0xFF1A1A1A)
private val ProphetRule = Color(0xFF222222)
private val ProphetGrayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@Composable
fun DailyProphetHome(
    now: ZonedDateTime,
    batteryPct: Int,
    batteryCharging: Boolean,
    wifiConnected: Boolean,
    quoteOffset: Int,
    rocStatus: String,
    slots: List<ProphetSlotUi>,
    useLineArt: Boolean,
    onOpenDateSettings: () -> Unit,
    onCycleQuote: () -> Unit,
    onSlotClick: (ProphetSlotUi) -> Unit,
    onSlotLongClick: (ProphetSlotUi) -> Unit,
    onEmptySlotClick: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenAllApps: () -> Unit,
    onFullRefresh: () -> Unit
) {
    Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .drawNewspaperFrame()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val compactVertical = maxHeight < (660.dp * fontScale)

            Column(
                modifier = if (compactVertical) {
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxSize()
                }
            ) {
                ProphetStatusStrip(
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    wifiConnected = wifiConnected
                )
                HorizontalDivider(thickness = 1.dp, color = ProphetRule)
                Spacer(Modifier.height(6.dp))

                ProphetMasthead()
                Spacer(Modifier.height(6.dp))
                ProphetDoubleRule()
                Spacer(Modifier.height(8.dp))

                ProphetTimeSection(
                    now = now,
                    quoteOffset = quoteOffset,
                    rocStatus = rocStatus,
                    onOpenDateSettings = onOpenDateSettings,
                    onCycleQuote = onCycleQuote
                )
                Spacer(Modifier.height(10.dp))

                ProphetAppsSectionHeader()
                Spacer(Modifier.height(8.dp))

                ProphetAppGrid(
                    slots = slots,
                    useLineArt = useLineArt,
                    compactVertical = compactVertical,
                    fontScale = fontScale,
                    onSlotClick = onSlotClick,
                    onSlotLongClick = onSlotLongClick,
                    onEmptySlotClick = onEmptySlotClick,
                    modifier = if (compactVertical) Modifier.fillMaxWidth() else Modifier.weight(1f)
                )

                Spacer(Modifier.height(8.dp))
                ProphetFooter(
                    onOpenThemeSettings = onOpenThemeSettings,
                    onOpenAllApps = onOpenAllApps,
                    onFullRefresh = onFullRefresh
                )
            }
        }
    }
}

private fun Modifier.drawNewspaperFrame(): Modifier = drawBehind {
    val outerStroke = 1.2.dp.toPx()
    val innerOffset = 4.dp.toPx()
    val innerStroke = 2.dp.toPx()

    drawRect(
        color = ProphetInk,
        topLeft = Offset.Zero,
        size = size,
        style = Stroke(width = outerStroke)
    )
    drawRect(
        color = ProphetInk,
        topLeft = Offset(innerOffset, innerOffset),
        size = androidx.compose.ui.geometry.Size(
            (size.width - innerOffset * 2).coerceAtLeast(0f),
            (size.height - innerOffset * 2).coerceAtLeast(0f)
        ),
        style = Stroke(width = innerStroke)
    )

    // Vintage broadsheet / parchment scroll corner flourishes at all 4 corners
    val arm = 24.dp.toPx()
    val pad = innerOffset + 3.dp.toPx()
    val step = 5.dp.toPx()
    val starCenter = 7.5.dp.toPx()
    val starOuter = 5.dp.toPx()
    val starInner = 1.7.dp.toPx()
    val curlR = 3.2.dp.toPx()

    val corners = listOf(
        Triple(pad, pad, 1f to 1f),
        Triple(size.width - pad, pad, -1f to 1f),
        Triple(pad, size.height - pad, 1f to -1f),
        Triple(size.width - pad, size.height - pad, -1f to -1f)
    )
    for ((ox, oy, dir) in corners) {
        val (sx, sy) = dir
        fun pt(dx: Float, dy: Float) = Offset(ox + sx * dx, oy + sy * dy)

        // Outer bold stepped corner bracket with curled scroll tips
        val bracket = Path().apply {
            moveTo(pt(arm, 0f).x, pt(arm, 0f).y)
            lineTo(pt(step, 0f).x, pt(step, 0f).y)
            lineTo(pt(step, step).x, pt(step, step).y)
            lineTo(pt(0f, step).x, pt(0f, step).y)
            lineTo(pt(0f, arm).x, pt(0f, arm).y)
        }
        drawPath(
            path = bracket,
            color = ProphetInk,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
        )

        // Scroll volute curls along both horizontal & vertical arms
        val scrollH = Path().apply {
            moveTo(pt(arm, 0f).x, pt(arm, 0f).y)
            cubicTo(
                pt(arm + curlR * 1.4f, 0f).x, pt(arm + curlR * 1.4f, 0f).y,
                pt(arm + curlR * 1.4f, curlR * 2.1f).x, pt(arm + curlR * 1.4f, curlR * 2.1f).y,
                pt(arm - curlR * 0.4f, curlR * 2.1f).x, pt(arm - curlR * 0.4f, curlR * 2.1f).y
            )
            cubicTo(
                pt(arm - curlR * 1.3f, curlR * 2.1f).x, pt(arm - curlR * 1.3f, curlR * 2.1f).y,
                pt(arm - curlR * 1.3f, curlR * 0.9f).x, pt(arm - curlR * 1.3f, curlR * 0.9f).y,
                pt(arm - curlR * 0.3f, curlR * 0.9f).x, pt(arm - curlR * 0.3f, curlR * 0.9f).y
            )
        }
        drawPath(scrollH, ProphetInk, style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round))

        val scrollV = Path().apply {
            moveTo(pt(0f, arm).x, pt(0f, arm).y)
            cubicTo(
                pt(0f, arm + curlR * 1.4f).x, pt(0f, arm + curlR * 1.4f).y,
                pt(curlR * 2.1f, arm + curlR * 1.4f).x, pt(curlR * 2.1f, arm + curlR * 1.4f).y,
                pt(curlR * 2.1f, arm - curlR * 0.4f).x, pt(curlR * 2.1f, arm - curlR * 0.4f).y
            )
            cubicTo(
                pt(curlR * 2.1f, arm - curlR * 1.3f).x, pt(curlR * 2.1f, arm - curlR * 1.3f).y,
                pt(curlR * 0.9f, arm - curlR * 1.3f).x, pt(curlR * 0.9f, arm - curlR * 1.3f).y,
                pt(curlR * 0.9f, arm - curlR * 0.3f).x, pt(curlR * 0.9f, arm - curlR * 0.3f).y
            )
        }
        drawPath(scrollV, ProphetInk, style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round))

        // Inner hairline accent frame
        val innerArm = 15.dp.toPx()
        val innerOff = 2.8.dp.toPx()
        val hairline = Path().apply {
            moveTo(pt(innerArm, innerOff).x, pt(innerArm, innerOff).y)
            lineTo(pt(innerOff, innerOff).x, pt(innerOff, innerOff).y)
            lineTo(pt(innerOff, innerArm).x, pt(innerOff, innerArm).y)
        }
        drawPath(hairline, ProphetInk, style = Stroke(width = 0.9.dp.toPx()))

        // 4-point magical star medallion anchored in each corner
        val sc = pt(starCenter, starCenter)
        val star = Path().apply {
            moveTo(sc.x, sc.y - starOuter)
            lineTo(sc.x + starInner, sc.y - starInner)
            lineTo(sc.x + starOuter, sc.y)
            lineTo(sc.x + starInner, sc.y + starInner)
            lineTo(sc.x, sc.y + starOuter)
            lineTo(sc.x - starInner, sc.y + starInner)
            lineTo(sc.x - starOuter, sc.y)
            lineTo(sc.x - starInner, sc.y - starInner)
            close()
        }
        drawPath(star, ProphetInk)
        drawCircle(Color.White, radius = 1.1.dp.toPx(), center = sc)
    }
}

@Composable
private fun ProphetStatusStrip(
    batteryPct: Int,
    batteryCharging: Boolean,
    wifiConnected: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "每日閱讀特刊",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = ProphetSubInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        val netLabel = if (wifiConnected) "Wi-Fi" else "無 Wi-Fi"
        val pctLabel = if (batteryPct >= 0) "$batteryPct%" else "--%"
        val chargePrefix = if (batteryCharging) "⚡" else ""
        Text(
            text = "$netLabel $chargePrefix$pctLabel",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = ProphetInk
        )
        Spacer(Modifier.width(6.dp))
        ProphetBatteryIcon(
            percent = if (batteryPct >= 0) batteryPct else 0,
            modifier = Modifier.size(width = 22.dp, height = 12.dp),
            tint = ProphetInk
        )
    }
}

@Composable
private fun ProphetMasthead() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ProphetCrestIcon(modifier = Modifier.size(24.dp), tint = ProphetInk)
        Spacer(Modifier.height(2.dp))
        Text(
            text = "THE DAILY PROPHET",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = ProphetInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .background(ProphetInk)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "預言家日報",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = 1.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "電子紙閱讀首頁",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = ProphetSubInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProphetDoubleRule() {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 2.dp, color = ProphetInk)
        Spacer(Modifier.height(2.dp))
        HorizontalDivider(thickness = 0.8.dp, color = ProphetInk)
    }
}

@Composable
private fun ProphetTimeSection(
    now: ZonedDateTime,
    quoteOffset: Int,
    rocStatus: String,
    onOpenDateSettings: () -> Unit,
    onCycleQuote: () -> Unit
) {
    val edition = remember(now.monthValue) { DailyProphetRules.seasonEdition(now.monthValue) }
    val timeText = remember(now.hour, now.minute) {
        now.format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    val dateText = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("yyyy年 M月 d日"))
    }
    val weekdayText = remember(now.dayOfWeek) {
        now.format(DateTimeFormatter.ofPattern("EEEE", Locale.TAIWAN))
    }
    val lunarText = remember(now.toLocalDate()) {
        val formatted = ReadingStandbyRenderer.formatLunar(GregorianCalendar.from(now))
        if (formatted.isNotEmpty()) "農曆$formatted" else ""
    }
    val quote = remember(now.dayOfYear, quoteOffset) {
        DailyProphetRules.quoteFor(now.dayOfYear, quoteOffset)
    }
    val holidayLine = rocStatus

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "✦ 今日時刻",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = ProphetInk,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = edition,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = ProphetSubInk
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.2.dp, ProphetInk)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenDateSettings
                    )
            ) {
                val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val stackTime = maxWidth < (340.dp * fontScale) || fontScale > 1.35f
                if (stackTime) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = timeText,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = ProphetInk,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(4.dp))
                        DateDetailsColumn(dateText, weekdayText, lunarText, holidayLine, Alignment.CenterHorizontally)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = timeText,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            color = ProphetInk,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(0.45f)
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 10.dp)
                                .width(1.dp)
                                .height(54.dp)
                                .background(Color(0xFF777777))
                        )
                        DateDetailsColumn(
                            dateText,
                            weekdayText,
                            lunarText,
                            holidayLine,
                            Alignment.End,
                            modifier = Modifier.weight(0.55f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            DashedRule()
            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCycleQuote
                    )
                    .semantics { contentDescription = "切換今日語錄" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = quote,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = ProphetSubInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                ProphetRefreshIcon(modifier = Modifier.size(16.dp), tint = ProphetSubInk)
            }
        }
    }
}

@Composable
private fun DateDetailsColumn(
    dateText: String,
    weekdayText: String,
    lunarText: String,
    holidayLine: String,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = alignment
    ) {
        Text(
            text = dateText,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = ProphetInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .border(1.dp, ProphetSubInk)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = weekdayText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ProphetInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (lunarText.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = lunarText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = ProphetSubInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        if (holidayLine.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = holidayLine,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = ProphetSubInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DashedRule() {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
    ) {
        drawLine(
            color = Color(0xFF888888),
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        )
    }
}

@Composable
private fun ProphetAppsSectionHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(thickness = 1.dp, color = ProphetInk, modifier = Modifier.weight(1f))
        Text(
            text = "  ✦ 常用程式 ✦  ",
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = ProphetInk
        )
        HorizontalDivider(thickness = 1.dp, color = ProphetInk, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ProphetAppGrid(
    slots: List<ProphetSlotUi>,
    useLineArt: Boolean,
    compactVertical: Boolean,
    fontScale: Float,
    onSlotClick: (ProphetSlotUi) -> Unit,
    onSlotLongClick: (ProphetSlotUi) -> Unit,
    onEmptySlotClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val compactRowHeight = (112.dp * fontScale).coerceAtLeast(112.dp)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (rowIdx in 0 until 3) {
            Row(
                modifier = if (compactVertical) {
                    Modifier.fillMaxWidth().height(compactRowHeight)
                } else {
                    Modifier.fillMaxWidth().weight(1f)
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (colIdx in 0 until 3) {
                    val slotIdx = rowIdx * 3 + colIdx
                    val slot = slots.getOrNull(slotIdx)
                    ProphetAppTile(
                        slot = slot,
                        useLineArt = useLineArt,
                        onClick = {
                            if (slot != null) onSlotClick(slot) else onEmptySlotClick()
                        },
                        onLongClick = {
                            if (slot != null) onSlotLongClick(slot) else onEmptySlotClick()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProphetAppTile(
    slot: ProphetSlotUi?,
    useLineArt: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .border(1.1.dp, ProphetInk)
            .padding(2.5.dp)
            .border(0.7.dp, Color(0xFF777777))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val tileWidth = maxWidth
        val spacious = maxHeight >= 115.dp
        val lineIconSize = if (spacious) 46.dp else 38.dp
        val appIconSize = if (spacious) 50.dp else 40.dp
        val titleBaseSize = if (spacious) 16.5.sp else 15.5.sp
        val titleMinSize = if (spacious) 14.sp else 13.5.sp
        val subtitleSize = if (spacious) 14.sp else 13.sp

        if (slot == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "+",
                    fontSize = 26.sp,
                    color = ProphetSubInk
                )
                Text(
                    text = "加入程式",
                    fontSize = 14.sp,
                    color = ProphetSubInk
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val appIcon = slot.appIcon
                if (useLineArt || appIcon == null) {
                    ProphetLineIcon(
                        key = slot.iconKey,
                        modifier = Modifier.size(lineIconSize),
                        tint = ProphetInk
                    )
                } else {
                    Image(
                        bitmap = appIcon,
                        contentDescription = slot.title,
                        contentScale = ContentScale.Fit,
                        colorFilter = ProphetGrayscale,
                        modifier = Modifier.size(appIconSize)
                    )
                }
                Spacer(Modifier.height(if (spacious) 8.dp else 5.dp))
                AutoFitSingleLineText(
                    text = slot.title,
                    color = ProphetInk,
                    baseFontSize = titleBaseSize,
                    minFontSize = titleMinSize,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    layoutKey = tileWidth,
                    modifier = Modifier.fillMaxWidth()
                )
                if (slot.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = slot.subtitle,
                        fontSize = subtitleSize,
                        fontWeight = FontWeight.Medium,
                        color = ProphetSubInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ProphetFooter(
    onOpenThemeSettings: () -> Unit,
    onOpenAllApps: () -> Unit,
    onFullRefresh: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .border(1.dp, ProphetInk)
                .clickable(onClick = onOpenThemeSettings)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProphetGearIcon(modifier = Modifier.size(14.dp), tint = ProphetInk)
            Spacer(Modifier.width(5.dp))
            Text(
                text = "桌面設定",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = ProphetInk
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .border(1.dp, ProphetInk)
                .clickable(onClick = onOpenAllApps)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "全部 App",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = ProphetInk
            )
        }
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .border(1.dp, ProphetInk)
                .clickable(onClick = onFullRefresh)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "全刷",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = ProphetInk
            )
        }
    }
}
