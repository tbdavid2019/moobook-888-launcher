// molauncher contributors: added for 888theme ROC calendar home layout, 2026-12-17. SPDX-License-Identifier: Apache-2.0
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CalInk = Color.Black
private val CalSubInk = Color(0xFF1A1A1A)
private val CalHolidayBg = Color(0xFFEDEDED)
private val CalGridLine = Color(0xFFBBBBBB)
private val CalGrayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@Composable
fun RocCalendarHome(
    now: ZonedDateTime,
    lunarText: String,
    weatherCoordinator: WeatherCoordinator,
    weatherRepository: WeatherRepository,
    batteryPct: Int,
    batteryCharging: Boolean,
    wifiConnected: Boolean,
    rocSchedules: Map<Int, RocYearSchedule>,
    rocStates: Map<Int, RocYearLoadState>,
    favoriteApps: List<DeskApp>,
    grayscaleIcons: Boolean,
    onEnsureYear: (Int) -> Unit,
    onRefreshYear: (Int) -> Unit,
    onOpenDateSettings: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onFullRefresh: () -> Unit,
    onOpenAllApps: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onEditFavorites: () -> Unit
) {
    val today = now.toLocalDate()
    var followToday by rememberSaveable { mutableStateOf(true) }
    var displayedMonthStr by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }

    LaunchedEffect(today, followToday) {
        if (followToday) {
            displayedMonthStr = YearMonth.from(today).toString()
            selectedEpochDay = today.toEpochDay()
        }
    }

    val displayedMonth = remember(displayedMonthStr) { YearMonth.parse(displayedMonthStr) }
    val selectedDate = remember(selectedEpochDay) { LocalDate.ofEpochDay(selectedEpochDay) }

    LaunchedEffect(displayedMonth.year) {
        onEnsureYear(displayedMonth.year)
    }
    LaunchedEffect(selectedDate.year) {
        onEnsureYear(selectedDate.year)
    }

    Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val compactVertical = maxHeight < (680.dp * fontScale)

            Column(
                modifier = if (compactVertical) {
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxSize()
                },
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RocTopHeader(
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    wifiConnected = wifiConnected,
                    onOpenThemeSettings = onOpenThemeSettings,
                    onFullRefresh = onFullRefresh,
                    onRefresh = { onRefreshYear(displayedMonth.year) },
                    onOpenAllApps = onOpenAllApps
                )
                HorizontalDivider(thickness = 2.dp, color = CalInk)

                RocHeroSummary(
                    now = now,
                    today = today,
                    selectedDate = selectedDate,
                    lunarText = lunarText,
                    weatherCoordinator = weatherCoordinator,
                    weatherRepository = weatherRepository,
                    rocSchedules = rocSchedules,
                    rocStates = rocStates,
                    onRetryYear = { onRefreshYear(selectedDate.year) },
                    onOpenDateSettings = onOpenDateSettings
                )

                RocMonthBar(
                    displayedMonth = displayedMonth,
                    onPrev = {
                        val nextMonth = displayedMonth.minusMonths(1)
                        followToday = (nextMonth == YearMonth.from(today))
                        displayedMonthStr = nextMonth.toString()
                        selectedEpochDay = (if (followToday) today else nextMonth.atDay(1)).toEpochDay()
                    },
                    onNext = {
                        val nextMonth = displayedMonth.plusMonths(1)
                        followToday = (nextMonth == YearMonth.from(today))
                        displayedMonthStr = nextMonth.toString()
                        selectedEpochDay = (if (followToday) today else nextMonth.atDay(1)).toEpochDay()
                    },
                    onToday = {
                        followToday = true
                        displayedMonthStr = YearMonth.from(today).toString()
                        selectedEpochDay = today.toEpochDay()
                    }
                )

                RocMonthGrid(
                    month = displayedMonth,
                    today = today,
                    selectedDate = selectedDate,
                    monthSchedule = rocSchedules[displayedMonth.year],
                    compactVertical = compactVertical,
                    fontScale = fontScale,
                    onSelectDate = { picked ->
                        followToday = (picked == today)
                        selectedEpochDay = picked.toEpochDay()
                    },
                    modifier = if (compactVertical) Modifier.fillMaxWidth() else Modifier.weight(1f)
                )

                RocMonthHighlightsBar(
                    month = displayedMonth,
                    schedule = rocSchedules[displayedMonth.year],
                    loadState = rocStates[displayedMonth.year] ?: RocYearLoadState.IDLE,
                    onRetryYear = { onRefreshYear(displayedMonth.year) }
                )

                HorizontalDivider(thickness = 1.5.dp, color = CalInk)

                RocQuickDock(
                    apps = favoriteApps.take(6),
                    grayscale = grayscaleIcons,
                    onLaunch = onLaunchApp,
                    onEdit = onEditFavorites
                )
            }
        }
    }
}

@Composable
private fun RocTopHeader(
    batteryPct: Int,
    batteryCharging: Boolean,
    wifiConnected: Boolean,
    onOpenThemeSettings: () -> Unit,
    onFullRefresh: () -> Unit,
    onRefresh: () -> Unit,
    onOpenAllApps: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val bat = if (batteryPct >= 0) "${if (batteryCharging) "充電中 " else "電量 "}$batteryPct%" else ""
        val net = if (wifiConnected) "" else "無 Wi-Fi"
        Text(
            text = listOf(bat, net).filter { it.isNotEmpty() }.joinToString(" · "),
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = CalInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        RocAction("主題", onOpenThemeSettings)
        Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(13.dp).background(CalInk))
        RocAction("全刷", onFullRefresh)
        Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(13.dp).background(CalInk))
        RocAction("重整", onRefresh)
        Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(13.dp).background(CalInk))
        RocAction("全部", onOpenAllApps)
    }
}

@Composable
private fun RocAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        Text(label, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = CalInk)
    }
}

@Composable
private fun RocHeroSummary(
    now: ZonedDateTime,
    today: LocalDate,
    selectedDate: LocalDate,
    lunarText: String,
    weatherCoordinator: WeatherCoordinator,
    weatherRepository: WeatherRepository,
    rocSchedules: Map<Int, RocYearSchedule>,
    rocStates: Map<Int, RocYearLoadState>,
    onRetryYear: () -> Unit,
    onOpenDateSettings: () -> Unit
) {
    val selectedSchedule = rocSchedules[selectedDate.year]
    val selectedState = rocStates[selectedDate.year] ?: RocYearLoadState.IDLE
    val activeDay = selectedSchedule?.days?.get(selectedDate)
    val dayStatus = when {
        selectedSchedule == null && selectedState == RocYearLoadState.LOADING -> "行事曆載入中"
        selectedSchedule == null && selectedState == RocYearLoadState.FAILED -> "假日未載入"
        selectedSchedule == null -> "未載入"
        else -> RocCalendarRules.dayBadge(activeDay).ifEmpty { "上班日" }
    }
    val countdown = remember(rocSchedules, today) {
        RocCalendarRules.nextNamedHoliday(rocSchedules, today)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, CalInk, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = if (selectedSchedule == null && selectedState == RocYearLoadState.FAILED) onRetryYear else onOpenDateSettings)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${selectedDate.year}年",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = CalInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .border(1.2.dp, CalInk, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = dayStatus,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = CalInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            val dateFormatted = selectedDate.format(DateTimeFormatter.ofPattern("M月d日 E", Locale.TAIWAN))
            val timeFormatted = now.format(DateTimeFormatter.ofPattern("HH:mm"))
            Text(
                text = if (selectedDate == today) "$dateFormatted $timeFormatted" else dateFormatted,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                color = CalInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val lunarShort = lunarText.substringBefore(" · ")
            val subParts = buildList {
                if (selectedDate == today && lunarShort.isNotEmpty()) add(lunarShort)
                if (countdown != null) add("距${countdown.first.description} ${countdown.second}天")
            }
            Text(
                text = subParts.joinToString(" · ").ifEmpty {
                    if (selectedSchedule == null && selectedState == RocYearLoadState.FAILED) "點此重新下載 ${selectedDate.year} 年行事曆"
                    else "點此設定日期與時區"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = CalInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier
                .padding(horizontal = 12.dp)
                .width(1.5.dp)
                .height(60.dp)
                .background(CalInk)
        )
        WeatherPanel(now, weatherCoordinator, weatherRepository, Modifier.weight(0.95f))
    }
}

@Composable
private fun RocMonthBar(
    displayedMonth: YearMonth,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${displayedMonth.year} 年 ${displayedMonth.monthValue} 月",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = CalInk,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        MonthNavChip("〈", "上一個月", onPrev)
        Spacer(Modifier.width(6.dp))
        MonthNavChip("今天", "跳回今天", onToday)
        Spacer(Modifier.width(6.dp))
        MonthNavChip("〉", "下一個月", onNext)
    }
}

@Composable
private fun MonthNavChip(label: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .border(1.2.dp, CalInk, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CalInk)
    }
}

@Composable
private fun RocMonthGrid(
    month: YearMonth,
    today: LocalDate,
    selectedDate: LocalDate,
    monthSchedule: RocYearSchedule?,
    compactVertical: Boolean,
    fontScale: Float,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val firstDay = month.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value % 7
    val totalDays = month.lengthOfMonth()
    val weekCount = (leadingBlanks + totalDays + 6) / 7
    val weekdays = listOf("日", "一", "二", "三", "四", "五", "六")
    val compactRowHeight = (52.dp * fontScale).coerceAtLeast(52.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.5.dp, CalInk, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111111))
                .padding(vertical = 5.dp)
        ) {
            weekdays.forEach { dayName ->
                Text(
                    text = dayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        for (week in 0 until weekCount) {
            if (week > 0) {
                HorizontalDivider(thickness = 0.8.dp, color = CalGridLine)
            }
            Row(
                modifier = if (compactVertical) {
                    Modifier.fillMaxWidth().height(compactRowHeight)
                } else {
                    Modifier.fillMaxWidth().weight(1f)
                }
            ) {
                for (col in 0 until 7) {
                    if (col > 0) {
                        Box(
                            Modifier
                                .width(0.8.dp)
                                .fillMaxHeight()
                                .background(CalGridLine)
                        )
                    }
                    val cellIdx = week * 7 + col
                    val dayNum = cellIdx - leadingBlanks + 1
                    val date = if (dayNum in 1..totalDays) month.atDay(dayNum) else null
                    val rocDay = date?.let { monthSchedule?.days?.get(it) }
                    RocDayCell(
                        date = date,
                        rocDay = rocDay,
                        scheduleLoaded = monthSchedule != null,
                        isToday = date == today,
                        isSelected = date == selectedDate,
                        isWeekend = col == 0 || col == 6,
                        onClick = { if (date != null) onSelectDate(date) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun RocDayCell(
    date: LocalDate?,
    rocDay: RocCalendarDay?,
    scheduleLoaded: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    isWeekend: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (date == null) {
        Box(modifier = modifier.background(Color(0xFFFAFAFA)))
        return
    }

    val isHoliday = if (scheduleLoaded) (rocDay?.isHoliday ?: isWeekend) else isWeekend
    val isMakeup = rocDay?.isMakeupWorkday == true
    val badge = RocCalendarRules.compactBadge(rocDay)
    val bgColor = if (isHoliday) CalHolidayBg else Color.White

    Column(
        modifier = modifier
            .background(bgColor)
            .then(
                if (isToday) Modifier.border(2.dp, CalInk)
                else if (isSelected) Modifier.border(1.2.dp, CalInk)
                else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .then(
                        if (isToday) Modifier
                            .background(CalInk, RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                        else Modifier
                    )
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isToday) Color.White else CalInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (isHoliday && !isToday && scheduleLoaded) {
                Text(
                    text = "休",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = CalInk,
                    maxLines = 1,
                    softWrap = false
                )
            } else if (isMakeup) {
                Text(
                    text = "班",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = CalInk,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .border(0.8.dp, CalInk, RoundedCornerShape(3.dp))
                        .padding(horizontal = 2.dp)
                )
            }
        }
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = CalInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun RocMonthHighlightsBar(
    month: YearMonth,
    schedule: RocYearSchedule?,
    loadState: RocYearLoadState,
    onRetryYear: () -> Unit
) {
    val highlights = remember(schedule, month) { RocCalendarRules.monthlyHighlights(schedule, month) }
    val summary = when {
        schedule == null && loadState == RocYearLoadState.LOADING -> "${month.year} 年中華民國行事曆載入中…"
        schedule == null && loadState == RocYearLoadState.FAILED -> "無法取得 ${month.year} 年行事曆（點擊此處重試）"
        schedule == null -> "${month.year} 年行事曆尚未載入"
        highlights.isEmpty() -> "本月無額外國定假日或補班日"
        else -> highlights.joinToString(" · ") { day ->
            val label = when {
                day.isMakeupWorkday && RocCalendarRules.isMakeupKeyword(day.description) -> day.description
                day.isMakeupWorkday -> "補班 ${day.description}".trim()
                else -> day.description
            }
            "${day.date.monthValue}/${day.date.dayOfMonth} $label"
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (schedule == null && loadState == RocYearLoadState.FAILED) Modifier.clickable(onClick = onRetryYear) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = summary,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = CalInk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RocQuickDock(
    apps: List<DeskApp>,
    grayscale: Boolean,
    onLaunch: (String) -> Unit,
    onEdit: () -> Unit
) {
    if (apps.isEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "尚未選擇常用應用",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = CalInk,
                modifier = Modifier.weight(1f)
            )
            RocAction("選擇應用", onEdit)
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        apps.forEach { app ->
            val bitmap = remember(app.packageName, app.icon) { app.icon.asImageBitmap() }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .border(1.2.dp, CalInk, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF6F6F6))
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onLaunch(app.packageName) },
                        onLongClick = onEdit
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    bitmap = bitmap,
                    contentDescription = app.label,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (grayscale) CalGrayscale else null,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(Modifier.height(4.dp))
                AutoFitSingleLineText(
                    text = app.label,
                    color = CalInk,
                    baseFontSize = 15.sp,
                    minFontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    layoutKey = app.packageName,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
