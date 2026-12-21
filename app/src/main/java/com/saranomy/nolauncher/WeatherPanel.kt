// molauncher contributors: added or modified for the reading dashboard, 2026-12-03. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun WeatherPanel(
    now: ZonedDateTime,
    coordinator: WeatherCoordinator,
    repository: WeatherRepository,
    modifier: Modifier = Modifier
) {
    val city = coordinator.city
    val data = coordinator.forecast
    val loading = coordinator.loading
    val failed = coordinator.failed
    var choosing by rememberSaveable { mutableStateOf(false) }
    val time = now.toInstant().toEpochMilli()

    LaunchedEffect(city.key, time / 60_000) {
        coordinator.refreshIfNeeded(force = false)
    }

    val today = data?.takeIf { WeatherRules.usable(it, city, time) }
    Column(modifier, verticalArrangement = Arrangement.Center) {
        Text(
            city.name + " ▾",
            fontSize = 18.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { choosing = true }
                .semantics { contentDescription = "設定天氣城市：${city.name}" }
        )
        if (today != null) {
            val kind = WeatherRules.kind(today.code)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                WeatherIcon(kind, Modifier.size(32.dp))
                Text(
                    "${today.temp.roundToInt()}°C",
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    maxLines = 1
                )
                Text(
                    kind.label,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            val obsTime = today.observedAt ?: today.fetchedAt
            val updated = Instant.ofEpochMilli(obsTime).atZone(now.zone)
                .format(DateTimeFormatter.ofPattern("HH:mm"))
            val range = "${today.low.roundToInt()}–${today.high.roundToInt()}°"
            val stale = failed || WeatherRules.isObservationStale(today, city, time)
            val statusLine = when {
                today.observedAt == null && stale -> "$range · 快取 $updated"
                today.observedAt == null -> "$range · 更新 $updated"
                stale -> "$range · 舊觀測 $updated"
                else -> "$range · 現在 $updated"
            }
            Text(
                text = statusLine,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            Text(
                text = if (loading) "讀取天氣…" else "天氣暫無資料",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            Text(
                text = when {
                    loading -> "同步氣象資料中"
                    failed -> "更新失敗，點擊重試"
                    else -> "點擊此處查詢天氣"
                },
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { coordinator.refreshIfNeeded(force = true) }
            )
        }
    }
    if (choosing) {
        WeatherCityPicker(repository, city, onDismiss = { choosing = false }) { selected ->
            coordinator.selectCity(selected)
            choosing = false
        }
    }
}

@Composable
private fun WeatherCityPicker(repository: WeatherRepository, selected: WeatherCity, onDismiss: () -> Unit, onSelect: (WeatherCity) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<WeatherCity>()) }
    var searching by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = { Text("天氣城市", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        footerHint = if (scrollState.canScrollForward) {
            { Text("▼ 向下滑動查看搜尋結果", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
        } else null,
        actions = { TextButton(onClick = onDismiss) { Text("關閉", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black) } }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .einkVerticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(end = 10.dp)
        ) {
            Text("目前：${selected.name}。點選城市即可儲存。", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth()) {
                WeatherCity.QUICK.forEach { city ->
                    TextButton(onClick = { onSelect(city) }, modifier = Modifier.weight(1f)) {
                        Text(city.name, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            OutlinedTextField(
                query,
                onValueChange = { query = it; results = emptyList(); message = "" },
                label = { Text("搜尋城市（中文或英文）") },
                singleLine = true,
                enabled = !searching,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                enabled = query.trim().length >= 2 && !searching,
                onClick = {
                    searching = true
                    message = ""
                    scope.launch {
                        try {
                            results = repository.search(query)
                            if (results.isEmpty()) message = "找不到城市，請嘗試英文名稱。"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            message = "搜尋失敗，請檢查網路後再試。"
                        } finally {
                            searching = false
                        }
                    }
                }
            ) { Text(if (searching) "搜尋中…" else "搜尋", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
            if (message.isNotEmpty()) Text(message, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            results.forEach { city ->
                Column(Modifier.fillMaxWidth().clickable { onSelect(city) }.padding(vertical = 10.dp)) {
                    Text(city.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(city.region, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
                }
            }
            Text("顯示所選城市的目前天氣與當日高低溫。資料：Open-Meteo（wttr.in 自動備援）；城市：GeoNames。", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
        }
    }
}

/** Small monochrome vector symbols, drawn locally for the e-ink screen. */
@Composable
private fun WeatherIcon(kind: WeatherKind, modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = kind.label }) {
        val s = size.minDimension
        val stroke = s * .075f
        fun point(x: Float, y: Float) = Offset(x * s, y * s)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(Color.Black, point(x1, y1), point(x2, y2), stroke, StrokeCap.Round)
        fun sun(cx: Float, cy: Float, r: Float) {
            drawCircle(Color.Black, s * r, point(cx, cy), style = Stroke(stroke))
            repeat(8) { i ->
                val a = i * Math.PI / 4
                line(
                    cx + cos(a).toFloat() * r * 1.5f,
                    cy + sin(a).toFloat() * r * 1.5f,
                    cx + cos(a).toFloat() * r * 1.9f,
                    cy + sin(a).toFloat() * r * 1.9f
                )
            }
        }
        fun cloud() {
            val p = Path().apply {
                moveTo(s * .22f, s * .67f)
                cubicTo(s * .02f, s * .67f, s * .02f, s * .35f, s * .25f, s * .36f)
                cubicTo(s * .3f, s * .1f, s * .66f, s * .1f, s * .73f, s * .37f)
                cubicTo(s * .98f, s * .32f, s * 1.02f, s * .67f, s * .8f, s * .67f)
                close()
            }
            drawPath(p, Color.White)
            drawPath(p, Color.Black, style = Stroke(stroke))
        }
        when (kind) {
            WeatherKind.SUN -> sun(.5f, .5f, .22f)
            WeatherKind.PARTLY_CLOUDY -> { sun(.28f, .26f, .13f); cloud() }
            WeatherKind.FOG -> { cloud(); line(.14f, .78f, .86f, .78f); line(.24f, .91f, .76f, .91f) }
            WeatherKind.RAIN, WeatherKind.DRIZZLE, WeatherKind.FREEZING_RAIN -> {
                cloud(); for (x in listOf(.3f, .53f, .76f)) line(x, .77f, x - .06f, .93f)
            }
            WeatherKind.SLEET -> {
                cloud()
                line(.32f, .76f, .27f, .92f)
                line(.53f, .76f, .53f, .94f); line(.46f, .85f, .60f, .85f)
                line(.74f, .76f, .69f, .92f)
            }
            WeatherKind.SNOW -> {
                cloud()
                for (x in listOf(.3f, .7f)) {
                    line(x, .77f, x, .97f); line(x - .08f, .82f, x + .08f, .92f); line(x - .08f, .92f, x + .08f, .82f)
                }
            }
            WeatherKind.THUNDER -> { cloud(); line(.56f, .7f, .4f, .85f); line(.4f, .85f, .58f, .85f); line(.58f, .85f, .44f, .99f) }
            WeatherKind.CLOUD -> cloud()
            WeatherKind.UNKNOWN -> { drawCircle(Color.Black, s * .34f, point(.5f, .5f), style = Stroke(stroke)); line(.28f, .5f, .72f, .5f) }
        }
    }
}
